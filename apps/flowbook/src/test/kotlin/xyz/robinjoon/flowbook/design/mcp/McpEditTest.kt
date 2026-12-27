package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.access.flow.json
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.flow.screen
import xyz.robinjoon.flowbook.design.domain.flow.space
import xyz.robinjoon.flowbook.support.McpTest

/** 화면을 통째로 다시 보내지 않고 요소 하나씩 고친다. */
class McpEditTest : McpTest() {
    @Test
    fun `요소를 넣고 바꾸고 빼는 연산을 이어서 적용한다`() {
        val flow = flow(space(), screen("a", SCREEN_A))

        val saved =
            write(
                flow,
                1,
                mapOf("edit" to "a", "after" to "title", "body" to """<label el="hint">설명</label><label>둘째 줄</label>"""),
                mapOf("set" to "a/hint", "inputs" to mapOf("text" to "고친 설명")),
                mapOf("edit" to "a", "replace" to "go", "body" to """<button el="next" go="next">계속</button>"""),
                mapOf("edit" to "a", "remove" to "title"),
                mapOf("edit" to "a", "into" to "root", "slot" to "content", "body" to "<chart>추이</chart>"),
            )

        assertThat(saved.path("version").intValue()).isEqualTo(2)
        assertThat(agent.ask(flow, "q" to "screen", "node" to "a").path("body").asString())
            .isEqualTo(
                """<stack el="root"><label el="hint">고친 설명</label><label el="label">둘째 줄</label>""" +
                    """<button el="next" go="next">계속</button><chart el="chart">추이</chart></stack>""",
            )
    }

    @Test
    fun `편집한 결과도 화면을 새로 그릴 때와 똑같이 검사한다`() {
        val flow = flow(space(), screen("a", SCREEN_A), *off, turnedOff)

        fun findings(vararg op: Pair<String, Any?>) =
            write(flow, 1, mapOf(*op)).path("findings").values().map { "${it.path("rule").asString()} ${it.path("at").asString()}" }

        assertThat(findings("edit" to "a", "after" to "title", "body" to "<ghost/>")).containsExactly("UNKNOWN_PART a/ghost")
        assertThat(findings("edit" to "a", "into" to "title", "slot" to "content", "body" to "<label>x</label>"))
            .containsExactly("UNKNOWN_SLOT a/title/content")
        assertThat(findings("edit" to "a-off", "remove" to "note")).containsExactly("BODY_NOT_ALLOWED a-off/note")
        assertThat(findings("edit" to "b", "remove" to "title")).containsExactly("UNKNOWN_ID b/title")
        assertThat(findings("edit" to "a", "remove" to "title")).containsExactly("UNKNOWN_ID a-off/title")
        assertThat(
            write(flow, 1, mapOf("edit" to "a", "remove" to "go", "body" to "<label/>")).path("at").asString(),
        ).isEqualTo("ops/0/body")
    }

    @Test
    fun `저장한 답은 남은 일을 규칙마다 세고 함께 달라진 상태를 알려 준다`() {
        val flow = flow(space(), screen("a", SCREEN_A), *off, turnedOff)

        val edited = write(flow, 1, mapOf("edit" to "a", "after" to "title", "body" to "<label>새 줄</label>"))
        val finished = write(flow, 2, screen("b", SCREEN_B))

        assertThat(edited).isEqualTo(json("""{"version":2,"stage":"screens","left":{"BODY_MISSING":1},"restyled":["a-off"]}"""))
        assertThat(finished).isEqualTo(json("""{"version":3,"stage":"complete"}"""))
    }

    @Test
    fun `상태에서 null로 화면의 입력값을 지우고 다시 읽은 그대로 보낼 수 있다`() {
        val wide = """<label el="title">첫 화면</label><button el="go" go="next" wide>다음</button>"""
        val flow = flow(space(), screen("a", wide), *off, turnedOff)

        write(flow, 1, mapOf("set" to "a-off/go", "inputs" to mapOf("wide" to null)))

        val changes = agent.ask(flow, "q" to "screen", "node" to "a-off")
        assertThat(changes.path("changes").path(1)).isEqualTo(json("""{"set":"go","inputs":{"wide":null}}"""))
        assertThat(agent.ask(flow, "q" to "screen", "node" to "a-off", "el" to "go").path("body").asString())
            .isEqualTo("""<button el="go" go="next">다음</button>""")
        val again = write(flow, 2, mapOf("state" to "a-off", "changes" to changes.path("changes")))
        assertThat(again.path("version").intValue()).isEqualTo(3)
        assertThat(agent.ask(flow, "q" to "screen", "node" to "a-off")).isEqualTo(changes)
    }

    @Test
    fun `기다리는 상태의 이동은 적지 않으면 시스템이 일으킨다`() {
        val waiting =
            mapOf(
                "id" to "a-load",
                "kind" to "state",
                "of" to "a",
                "state" to "loading",
                "name" to "읽는 중",
                "go" to listOf(mapOf("id" to "ok", "to" to "a")),
            )
        val cancel = waiting + ("go" to listOf(mapOf("id" to "ok", "to" to "a"), mapOf("id" to "stop", "to" to "end", "by" to "user")))
        val flow = flow(space(), mapOf("node" to cancel))

        val read =
            agent
                .ask(
                    flow,
                    "q" to "graph",
                    "node" to "a-load",
                ).path("nodes")
                .values()
                .single { it.path("id").asString() == "a-load" }

        assertThat(read.path("go")).isEqualTo(json("""[{"id":"ok","to":"a"},{"id":"stop","to":"end","by":"user"}]"""))
    }

    private val off =
        arrayOf(
            mapOf("node" to mapOf("id" to "a-off", "kind" to "state", "of" to "a", "state" to "other", "name" to "꺼짐")),
            node("start", "start", "open" to "a", "wake" to "a-off"),
        )
    private val turnedOff =
        mapOf("state" to "a-off", "changes" to listOf(mapOf("after" to "title", "body" to """<label el="note">꺼졌습니다</label>""")))
}

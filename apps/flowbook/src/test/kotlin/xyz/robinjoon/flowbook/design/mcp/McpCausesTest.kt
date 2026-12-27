package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.access.flow.json
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.flow.screen
import xyz.robinjoon.flowbook.support.McpTest

/** 거절에 적은 연산 번호가 틀리면 에이전트가 멀쩡한 연산을 고친다. 모르면 번호가 없어야 한다. */
class McpCausesTest : McpTest() {
    private val note = """<label el="note">글</label>"""

    @Test
    fun `없는 요소를 가리킨 연산을 고른다`() {
        val flow = flow(space(), screen("a", SCREEN_A))
        val same = node("a", "screen", "next" to "b")

        assertThat(causes(flow, same, mapOf("set" to "a/ghost", "inputs" to mapOf("text" to "x"))))
            .containsExactly("1 UNKNOWN_ID a/ghost")
        assertThat(causes(flow, same, screen("b", SCREEN_B), mapOf("edit" to "a", "remove" to "ghost")))
            .containsExactly("2 UNKNOWN_ID a/ghost")
        assertThat(causes(flow, state, change("before", "ghost")))
            .containsExactly("1 UNKNOWN_ID a-off/ghost")
    }

    @Test
    fun `요소의 ID가 겹치면 그 요소를 적은 연산을 고른다`() {
        val flow = flow(space(), screen("a", SCREEN_A))

        assertThat(
            causes(flow, node("a", "screen", "next" to "b"), screen("a", """<label el="x">가</label><button el="x" go="next">나</button>""")),
        ).containsExactly("1 DUPLICATE_ID a/x")
        assertThat(causes(flow, state, change("before", "title", """<label el="title">글</label>""")))
            .containsExactly("1 DUPLICATE_ID a-off/title")
        assertThat(causes(flow, node("c", "screen", "next" to "b"), screen("a", SCREEN_A))).containsExactly("0 DUPLICATE_ID c/next")
    }

    @Test
    fun `화면에서 뺀 요소를 상태가 쓰면 화면을 고친 연산을 고른다`() {
        val flow =
            flow(
                space(),
                screen("a", SCREEN_A),
                state,
                change("before", "title"),
                node(
                    "start",
                    "start",
                    "open" to "a",
                    "wake" to "a-off",
                ),
            )
        val without = """<label el="other">글</label><button el="go" go="next">다음</button>"""

        assertThat(causes(flow, state, screen("a", without))).containsExactly("- UNKNOWN_ID a-off/title")
        assertThat(causes(flow, screen("a", without))).containsExactly("0 UNKNOWN_ID a-off/title")
    }

    @Test
    fun `이동의 도착 노드를 지운 연산을 고르고 둘 다 고쳤으면 고르지 않는다`() {
        val flow = flow(space(), screen("a", SCREEN_A), screen("b", SCREEN_B))

        assertThat(causes(flow, mapOf("frame" to "phone"), mapOf("drop" to "b"))).contains("1 TARGET_MISSING a/next")
        assertThat(causes(flow, node("a", "screen", "next" to "b"), mapOf("drop" to "b"))).contains("- TARGET_MISSING a/next")
    }

    @Test
    fun `한 요청에서 앞의 값을 지우는 연산은 버리지 않고 거절한다`() {
        val flow = flow(space())
        val set = mapOf("set" to "a/title", "inputs" to mapOf("text" to "x"))

        assertThat(causes(flow, screen("a", SCREEN_A), screen("a", SCREEN_A))).containsExactly("1 DUPLICATE_ID a")
        assertThat(causes(flow, screen("a", SCREEN_A), set, screen("a", SCREEN_A))).containsExactly("2 DUPLICATE_ID a")
        assertThat(causes(flow, screen("a", SCREEN_A), mapOf("erase" to "a"))).containsExactly("1 DUPLICATE_ID a")
        assertThat(causes(flow, mapOf("frame" to "phone"), mapOf("frame" to "tablet"))).containsExactly("- DUPLICATE_ID frame")
    }

    @Test
    fun `버려질 태그와 글자는 저장하지 않고 알린다`() {
        fun drawn(piece: String) =
            screen("a", """$SCREEN_A<exception el="art" reason="그림" tried="chart">$piece</exception>${"<label>칸</label>".repeat(9)}""")
        val flow = flow(space())

        assertThat(causes(flow, drawn("<text>굵은 <b>글자</b></text>"))).containsExactly("0 UNKNOWN_PIECE a/art/b")
        assertThat(causes(flow, drawn("""<vector d="M0 0L9 9">글자</vector>"""))).containsExactly("0 TEXT_NOT_ALLOWED a/art/vector")
        assertThat(causes(flow, screen("a", """<button go="next" state>다음</button>"""))).containsExactly("0 STATE_NOT_SUPPORTED a/button")
        assertThat(write(flow, 1, drawn("<text>글자</text>")).path("version").intValue()).isEqualTo(2)
    }

    @Test
    fun `디자인 시스템을 바꾸다 거절되면 부품별로 묶어 1000바이트 안에 답한다`() {
        val space = space()
        val screens = (1..20).map { node("s$it", "screen", "t$it" to if (it == 20) "end" else "s${it + 1}") }
        val bodies =
            (1..20).map { screen("s$it", """${"<label>긴 화면에 되풀이해 놓은 글</label>".repeat(45)}<button go="t$it" tone="danger">다음</button>""") }
        val ops = listOf(mapOf("use_kit" to "latest"), node("start", "start", "open" to "s1"), node("end", "end")) + screens + bodies
        val created = agent.ok("write", "space" to space, "path" to "wide", "title" to "넓은 흐름", "opId" to opId(), "ops" to ops)
        val button =
            smallKit
                .mapNotNull { it["part"] as? Map<*, *> }
                .single { it["id"] == "button" }
                .mapNotNull { (key, value) ->
                    value?.let {
                        key to
                            it
                    }
                }.toMap()
        val drawn = """:host([state="disabled"]) p, :host([state="busy"]) p { opacity: .5 }"""
        val plainer =
            button + ("inputs" to (button.getValue("inputs") as List<*>).take(1)) +
                ("look" to mapOf("html" to "<p>{{label}}</p>", "css" to drawn))
        val upgrade = listOf(mapOf("drop" to mapOf("part" to "label")), mapOf("part" to plainer), mapOf("publish" to true))
        agent.ok("write", "kit" to space, "base" to 1, "opId" to opId(), "ops" to upgrade)

        val answer =
            agent.text(
                "write",
                mapOf(
                    "flow" to created.path("id").asString(),
                    "base" to 1,
                    "opId" to opId(),
                    "ops" to listOf(mapOf("frame" to "phone"), mapOf("use_kit" to "latest")),
                ),
            )

        assertThat(answer.toByteArray().size).isLessThanOrEqualTo(1_000)
        assertThat(json(answer))
            .isEqualTo(
                json(
                    """{"error":"rejected","findings":[
                    {"op":1,"rule":"UNKNOWN_PART","at":"s1/label","values":["label"],"count":900},
                    {"op":1,"rule":"UNKNOWN_INPUT","at":"s1/button/tone","values":["label"],"part":"button","count":20}],"total":920}""",
                ),
            )
    }

    @Test
    fun `걸린 부품이 많아도 묶은 거절은 1000바이트를 넘지 않고 전체 수를 알린다`() {
        val extra = (1..25).map { "a-part-with-a-rather-long-name-$it" }
        val label = smallKit.mapNotNull { it["part"] as? Map<*, *> }.single { it["id"] == "label" }
        val parts = extra.map { mapOf("part" to label.mapNotNull { (key, value) -> value?.let { key to it } }.toMap() + ("id" to it)) }
        val space = space(smallKit.dropLast(1) + parts + smallKit.last())
        val body = extra.joinToString("") { "<$it>글</$it><$it>글</$it>" }
        val flow = flow(space, screen("a", """$body<button go="next">다음</button>"""))
        val drops = extra.map { mapOf("drop" to mapOf("part" to it)) }
        agent.ok("write", "kit" to space, "base" to 1, "opId" to opId(), "ops" to drops + mapOf("publish" to true))

        val upgrade = mapOf("flow" to flow, "base" to 1, "opId" to opId(), "ops" to listOf(mapOf("use_kit" to "latest")))
        val answer = agent.text("write", upgrade)

        assertThat(answer.toByteArray().size).isLessThanOrEqualTo(1_000)
        assertThat(json(answer).path("total").intValue()).isEqualTo(50)
        assertThat(json(answer).path("findings").size()).isGreaterThan(3)
    }

    @Test
    fun `토큰을 지우면서 발행하다 걸리면 지운 연산을 고른다`() {
        val space = space()
        val ink = mapOf("token" to mapOf("name" to "ink", "kind" to "color", "value" to "#000", "usage" to "글자"))
        val gone = mapOf("drop" to mapOf("token" to "color"))
        val publish = mapOf("publish" to true)

        fun found(vararg ops: Map<String, Any?>) =
            agent
                .call("write", "kit" to space, "base" to 1, "opId" to opId(), "ops" to ops.toList())
                .path("findings")
                .values()
                .map { "${it.path("op").asString("-")} ${it.path("rule").asString()} ${it.path("values").path(2).asString()}" }

        assertThat(found(gone, ink, publish)).hasSize(5).containsOnly("0 LOOK_TOKEN_UNKNOWN color")
        val space8 = mapOf("token" to mapOf("name" to "color", "kind" to "space", "value" to "8px", "usage" to "간격"))
        assertThat(found(ink, space8, publish)).hasSize(5).containsOnly("1 LOOK_TOKEN_KIND color")
    }

    @Test
    fun `글자 토큰을 나눠 쓰려 하면 font를 쓰라고 알려 준다`() {
        val label = smallKit.mapNotNull { it["part"] as? Map<*, *> }.single { it["id"] == "label" }
        val look = mapOf("html" to "<p>{{text}}</p>", "css" to "p { font-size: var(--text); font-weight: 600 }")
        val part = label.mapNotNull { (key, value) -> value?.let { key to it } }.toMap() + ("look" to look)

        val refused = agent.call("write", "kit" to space(), "base" to 1, "opId" to opId(), "ops" to listOf(mapOf("part" to part)))

        assertThat(refused.path("findings")).isEqualTo(
            json(
                """[{"op":0,"rule":"FONT_ONLY","at":"label/css","values":["1","5","font-size"],"try":["font"]},
                {"op":0,"rule":"FONT_ONLY","at":"label/css","values":["1","29","font-weight"],"try":["font"]}]""",
            ),
        )
    }

    @Test
    fun `모양에 드러나지 않는 입력값과 상태가 있으면 초안은 받고 발행은 거절한다`() {
        val space = space()
        val blank =
            mapOf(
                "part" to
                    mapOf(
                        "id" to "blank",
                        "role" to "action",
                        "name" to "빈 부품",
                        "use" to "쓸 때",
                        "avoid" to "쓰지 않을 때",
                        "states" to listOf("disabled", "busy"),
                        "inputs" to listOf(mapOf("name" to "hint", "type" to "text")),
                        "look" to mapOf("html" to "<div></div>", "css" to """:host([state="busy"]) div { opacity: .5 }"""),
                    ),
            )

        val drafted = agent.ok("write", "kit" to space, "base" to 1, "opId" to opId(), "ops" to listOf(blank))
        val refused = agent.call("write", "kit" to space, "base" to 2, "opId" to opId(), "ops" to listOf(mapOf("publish" to true)))

        assertThat(drafted).isEqualTo(json("""{"version":2,"released":1,"left":{"LOOK_INPUT_UNSEEN":1,"LOOK_STATE_UNSEEN":1}}"""))
        val unseen =
            json("""[{"rule":"LOOK_INPUT_UNSEEN","at":"blank/hint"},{"rule":"LOOK_STATE_UNSEEN","at":"blank","values":["DISABLED"]}]""")
        assertThat(refused.path("findings").values().map { it.path("op").intValue() }).containsExactly(0, 0)
        assertThat(
            refused.path("findings").values().map {
                it.path("rule").asString()
            },
        ).isEqualTo(unseen.values().map { it.path("rule").asString() })
        val status = agent.ok("read", "space" to space, "ask" to listOf(mapOf("q" to "status"))).path("answers").path(0)
        assertThat(status.path("left")).isEqualTo(unseen)
    }

    private val state = mapOf("node" to mapOf("id" to "a-off", "kind" to "state", "of" to "a", "state" to "other", "name" to "꺼짐"))

    private fun change(
        kind: String,
        target: String,
        body: String = note,
    ) = mapOf("state" to "a-off", "changes" to listOf(mapOf(kind to target, "body" to body)))

    // 상태가 이어지지 않은 빈틈은 이 시험이 보려는 것이 아니다.
    private fun causes(
        flow: String,
        vararg ops: Map<String, Any?>,
    ): List<String> =
        write(flow, version(flow), *ops)
            .path("findings")
            .values()
            .map { "${it.path("op").asString("-")} ${it.path("rule").asString()} ${it.path("at").asString()}" }
            .filterNot { "a-off" in it && ("UNREACHABLE" in it || "NO_WAY" in it) }
}

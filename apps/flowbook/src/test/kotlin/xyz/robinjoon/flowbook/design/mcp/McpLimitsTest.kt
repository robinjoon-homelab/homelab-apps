package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.access.flow.json
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.flow.screen
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import java.io.File
import kotlin.time.measureTime

/** 에이전트가 읽는 양과 데이터베이스에 보내는 문장 수를 고정한다. */
class McpLimitsTest : McpTest() {
    @Test
    fun `도구는 늘 같은 순서로 여섯 개이고 설명은 모두 합해 8000바이트를 넘지 않는다`() {
        val tools = agent.request("tools/list", emptyMap<String, Any>()).path("tools")

        assertThat(
            tools.values().map { it.path("name").asString() },
        ).containsExactly("find", "read", "write", "comment", "upload", "manage")
        val size = McpClient.json.writeValueAsBytes(tools).size
        assertThat(size).isLessThanOrEqualTo(8_000)
        note("tools", size)
    }

    @Test
    fun `요소 11개 화면의 행은 1500바이트를 넘지 않는다`() {
        val labels = (1..9).joinToString("") { "<label>$it 번째 줄에 보이는 설명 글자</label>" }
        val flow = flow(space(), screen("a", """<stack>$labels<button go="next">다음 화면으로</button></stack>"""))

        val rows = agent.text("read", mapOf("flow" to flow, "ask" to listOf(mapOf("q" to "rows", "node" to "a"))))

        assertThat(
            McpClient.json
                .readTree(rows)
                .path("answers")
                .path(0)
                .path("rows")
                .size(),
        ).isEqualTo(11)
        assertThat(rows.toByteArray().size).isLessThanOrEqualTo(1_500)
        note("rows", rows.toByteArray().size)
    }

    @Test
    fun `규칙 하나를 어긴 쓰기의 거절은 1000바이트를 넘지 않는다`() {
        val flow = flow(space())
        val sign = """<exception reason="맞는 부품이 없음" tried="chart"><vector d="M0 0"/></exception>"""
        val drawn = """<label>글</label><button go="next">다음</button>$sign"""
        val sizes =
            listOf(drawn, SCREEN_A.replace("label", "ghost"), "<label>", "").map { body ->
                val answer = agent.text("write", mapOf("flow" to flow, "base" to 1, "opId" to opId(), "ops" to listOf(screen("a", body))))
                assertThat(answer).contains("\"rejected\"")
                answer.toByteArray().size
            }

        assertThat(sizes).allMatch { it <= 1_000 }
        note("rejected", sizes.max())
    }

    @Test
    fun `스키마에 맞지 않는 입력도 자리와 값을 JSON으로 알려 준다`() {
        val flow = flow(space())
        val write = mapOf("flow" to flow, "base" to 1, "opId" to opId(), "ops" to listOf(screen("a", SCREEN_A)))

        assertThat(agent.text("write", write + ("base" to "하나"))).isEqualTo("""{"error":"invalid","at":"base","values":["integer"]}""")
        assertThat(agent.text("write", write + ("ops" to "screen"))).isEqualTo("""{"error":"invalid","at":"ops","values":["array"]}""")
        assertThat(agent.text("write", write + ("ops" to listOf(1)))).isEqualTo("""{"error":"invalid","at":"ops/0","values":["object"]}""")
        assertThat(agent.text("read", mapOf("flow" to flow))).isEqualTo("""{"error":"invalid","at":"ask","values":["1-8 questions"]}""")
        assertThat(agent.text("find", mapOf("repository" to "x")))
            .isEqualTo("""{"error":"invalid","at":"repository","values":["remote","space","text","trashed","cursor"]}""")
    }

    @Test
    fun `빈틈이 없을 때 상태만 묻는 답은 500바이트를 넘지 않는다`() {
        val flow = flow(space(), screen("a", SCREEN_A), screen("b", SCREEN_B))

        val status = agent.text("read", mapOf("flow" to flow, "ask" to listOf(mapOf("q" to "status"))))

        assertThat(status).contains("\"total\":0")
        assertThat(status.toByteArray().size).isLessThanOrEqualTo(500)
        note("status", status.toByteArray().size)
    }

    @Test
    fun `빈틈이 많으면 앞의 20개와 전체 수만 준다`() {
        val lonely = (1..30).map { node("n$it", "screen") }.toTypedArray()
        val flow = flow(space(), *lonely)

        val status = agent.ask(flow, "q" to "status")

        assertThat(status.path("left").size()).isEqualTo(20)
        assertThat(status.path("total").intValue()).isEqualTo(60)
    }

    @Test
    fun `한도를 넘으면 자리와 한도를 알려 준다`() {
        val flow = flow(space())
        val labels = "<label>x</label>"
        val state = mapOf("node" to mapOf("id" to "a-off", "kind" to "state", "of" to "a", "state" to "other", "name" to "꺼짐"))
        val hides = mapOf("state" to "a-off", "changes" to List(201) { mapOf("hide" to "title") })
        val long = "가".repeat(5_001)
        val cases =
            mapOf(
                listOf(mapOf("node" to mapOf("id" to "x", "kind" to "end", "name" to "가".repeat(101)))) to "TOO_LONG x/name 100",
                listOf(mapOf("node" to mapOf("id" to "x", "kind" to "end", "name" to "x", "purpose" to "가".repeat(501)))) to
                    "TOO_LONG x/purpose 500",
                listOf(screen("a", "$labels$SCREEN_A".replace("첫 화면", long))) to "TOO_LONG a/title/text 5000",
                listOf(screen("a", labels.repeat(1_001))) to "TOO_MANY_ELEMENTS a 1000",
                listOf(screen("a", SCREEN_A), state, hides) to "TOO_MANY_CHANGES a-off 200",
            )

        for ((ops, expected) in cases) {
            val answer = write(flow, 1, *ops.toTypedArray())
            val found =
                answer.path("findings").values().map {
                    "${it.path("rule").asString()} ${it.path("at").asString()} ${it.path("values").path(0).asString()}"
                }
            assertThat(found).describedAs(expected).contains(expected)
            assertThat(answer.toString().toByteArray().size).isLessThanOrEqualTo(1_000)
        }
    }

    @Test
    fun `흐름 하나에 노드를 500개까지 둔다`() {
        val space = space()
        val more = (1..497).map { node("n$it", "external", "g$it" to "end") }
        val flow = flow(space, *more.take(400).toTypedArray())

        assertThat(write(flow, 1, *more.drop(400).take(96).toTypedArray()).path("version").intValue()).isEqualTo(2)
        val refused = write(flow, 2, more.last())

        assertThat(refused.path("findings")).isEqualTo(json("""[{"op":0,"rule":"TOO_MANY_NODES","values":["500"]}]"""))
    }

    @Test
    fun `충돌한 값이 8000바이트를 넘으면 대상만 알려 준다`() {
        val flow = flow(space())
        val wide = """<stack>${"<label>긴 화면에 되풀이해 놓은 글</label>".repeat(200)}<button go="next">다음</button></stack>"""
        write(flow, 1, screen("a", wide), mapOf("frame" to "phone"))

        val answer =
            agent.text(
                "write",
                mapOf(
                    "flow" to flow,
                    "base" to 1,
                    "opId" to opId(),
                    "ops" to listOf(screen("a", SCREEN_A), mapOf("frame" to "tablet")),
                ),
            )

        assertThat(json(answer)).isEqualTo(json("""{"error":"conflict","version":2,"changed":["body a","frame"]}"""))
    }

    @Test
    fun `저장과 조회가 보내는 문장 수는 흐름의 크기와 상관없이 정해져 있다`() {
        val space = space()
        val flow = flow(space, screen("a", SCREEN_A))

        // 재전송 자리 잡기, 오래된 기록 치우기, 흐름 잠그고 읽기, 흐름 갱신, 버전 추가, 재전송 결과 남기기.
        assertThat(statements.during { write(flow, 1, screen("b", SCREEN_B)) }).isEqualTo(6)
        // 읽은 버전이 다르면 그때의 본문을 한 번 더 읽는다.
        assertThat(statements.during { write(flow, 1, mapOf("frame" to "phone")) }).isEqualTo(7)
        val set = mapOf("set" to "a/title", "inputs" to mapOf("text" to "바꿈"))
        assertThat(
            statements.during { agent.ok("write", "flow" to flow, "base" to 3, "ops" to listOf(set), "dryRun" to true) },
        ).isEqualTo(1)
        // 열린 스레드 수를 함께 센다.
        assertThat(statements.during { agent.ask(flow, "q" to "status") }).isEqualTo(2)
        assertThat(statements.during { agent.ok("find", "space" to space) }).isEqualTo(2)
    }

    @Test
    fun `큰 흐름에서 글자 하나를 고친다`() {
        val nodes = (1..40).map { node("s$it", "screen", "t$it" to if (it == 40) "end" else "s${it + 1}") }
        val bodies =
            (1..40).map { index ->
                val labels = (1..23).joinToString("") { "<label>화면 $index 줄 $it</label>" }
                screen("s$index", """<stack>$labels<button el="go" go="t$index">다음</button></stack>""")
            }
        val enter = listOf(mapOf("use_kit" to "latest"), node("start", "start", "open" to "s1"), node("end", "end"))
        val request = arrayOf("space" to space(), "path" to "big", "title" to "큰 흐름", "opId" to opId(), "ops" to enter + nodes + bodies)
        val flow = agent.ok("write", *request).path("id").asString()

        val times =
            (1..60).map { round ->
                val set = mapOf("set" to "s7/label-3", "inputs" to mapOf("text" to "고침 $round"))
                measureTime { check(write(flow, round, set).path("version").intValue() == round + 1) }.inWholeMicroseconds
            }
        val steady = times.drop(20).sorted()
        note(
            "save-ms",
            "first=${times[0] / 1000.0} median=${steady[steady.size / 2] / 1000.0} p95=${steady[(steady.size * 95) / 100] / 1000.0}",
        )
        assertThat(agent.ask(flow, "q" to "screen", "node" to "s7", "el" to "label-3").path("body").asString()).contains("고침 60")
    }

    // 보고에 쓸 실제 값을 남긴다.
    private fun note(
        name: String,
        value: Any,
    ) = File("build/mcp-$name.txt").writeText("$name $value\n")
}

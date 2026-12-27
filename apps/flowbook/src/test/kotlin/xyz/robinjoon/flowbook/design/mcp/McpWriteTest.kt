package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.access.flow.json
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.flow.screen
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest

class McpWriteTest : McpTest() {
    @Test
    fun `판정만 하면 저장하지 않고 이어서 저장하면 같은 판정이 나온다`() {
        val flow = flow(space())
        val request = arrayOf("flow" to flow, "base" to 1, "ops" to listOf(screen("a", SCREEN_A)))

        val judged = agent.ok("write", *request, "dryRun" to true)

        assertThat(judged).isEqualTo(json("""{"stage":"screens","left":{"BODY_MISSING":1},"dry_run":true}"""))
        assertThat(version(flow)).isEqualTo(1)
        val saved = agent.ok("write", *request, "opId" to opId())
        assertThat(saved).isEqualTo(json("""{"version":2,"stage":"screens","left":{"BODY_MISSING":1}}"""))
        val refused = agent.call("write", "flow" to flow, "base" to 2, "ops" to listOf(screen("b", "<ghost/>")), "dryRun" to true)
        assertThat(refused.path("error").asString()).isEqualTo("rejected")
    }

    @Test
    fun `거절은 원인이 된 연산과 자리와 고칠 값을 알려 준다`() {
        val flow = flow(space())

        val rejected =
            write(
                flow,
                1,
                screen("a", SCREEN_A),
                screen("b", """<label>글</label><button go="done" tone="loud">끝</button><button state="error" stay="준비 중">뒤</button>"""),
            )

        assertThat(rejected)
            .isEqualTo(
                json(
                    """{"error":"rejected","findings":[
                    {"op":1,"rule":"INPUT_MISMATCH","at":"b/button/tone","values":["plain","danger"]},
                    {"op":1,"rule":"STATE_NOT_SUPPORTED","at":"b/button-2","values":["DISABLED","BUSY"]}],"total":2}""",
                ),
            )
        assertThat(version(flow)).isEqualTo(1)
    }

    @Test
    fun `같은 본문을 여러 연산이 고쳤으면 어느 연산 때문인지 고르지 않는다`() {
        val set = mapOf("set" to "a/go", "inputs" to mapOf("tone" to "loud"))

        val rejected = write(flow(space()), 1, screen("a", SCREEN_A), set)

        assertThat(
            rejected.path("findings"),
        ).isEqualTo(json("""[{"rule":"INPUT_MISMATCH","at":"a/go/tone","values":["plain","danger"]}]"""))
    }

    @Test
    fun `적지 않은 요소 ID는 적은 ID나 이미 있는 상태의 ID와 겹치지 않게 붙인다`() {
        val label = "<label>글</label>"
        val failed = mapOf("node" to mapOf("id" to "b-failed", "name" to "실패", "kind" to "state", "of" to "b", "state" to "failed"))
        val note = mapOf("state" to "b-failed", "changes" to listOf(mapOf("before" to "title", "body" to label)))
        val lost = mapOf("id" to "lost", "to" to "b-failed", "by" to "system")
        val second =
            mapOf(
                "node" to mapOf("id" to "b", "name" to "b", "kind" to "screen", "go" to listOf(mapOf("id" to "done", "to" to "end"), lost)),
            )
        val flow = flow(space())
        assertThat(write(flow, 1, second, failed, screen("b", SCREEN_B), note).path("version").intValue()).isEqualTo(2)

        val redrawn = """$label<label el="label-3">글</label><label el="title">글</label>$label<button el="go" go="done">끝</button>"""
        assertThat(write(flow, 2, screen("b", redrawn)).path("version").intValue()).isEqualTo(3)

        fun ids(node: String) =
            agent
                .ask(flow, "q" to "rows", "node" to node)
                .path("rows")
                .values()
                .map { it.path(0).asString() }
        assertThat(ids("b")).containsExactly("label-2", "label-3", "title", "label-4", "go")
        assertThat(ids("b-failed")).containsExactly("label-2", "label-3", "label", "title", "label-4", "go")
    }

    @Test
    fun `여러 연산이 함께 만든 문제에는 연산 번호를 적지 않는다`() {
        val flow = flow(space())
        val sign = """<exception reason="서명" tried="label"><vector d="M0 0L9 9"/></exception>"""
        val exception = """<label>글</label><button go="GO">가기</button>$sign"""
        val parts = "<label>칸</label>".repeat(9)

        val rejected =
            write(
                flow,
                1,
                node("a", "screen", "next" to "b", "more" to "c"),
                node("c", "screen", "c-done" to "end"),
                screen("a", exception.replace("GO", "next") + parts),
                screen("b", exception.replace("GO", "done") + parts),
                screen("c", exception.replace("GO", "c-done")),
            )

        val rules =
            rejected.path("findings").values().map {
                listOf(it.path("rule").asString(), it.path("op").asString("없음"), it.path("try").toString())
            }
        assertThat(rules).containsExactly(
            listOf("EXEMPTION_RATIO_EXCEEDED", "4", """["chart"]"""),
            listOf("EXEMPTION_REPEATED", "4", """["chart"]"""),
        )
        val dropped = write(flow, 1, node("a", "screen", "next" to "end"), screen("a", SCREEN_A))
        assertThat(dropped.path("findings")).isEqualTo(json("""[{"rule":"UNREACHABLE","at":"b"}]"""))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "<label>끝나지 않음                   | MARKUP_BROKEN   | 1 | 14",
            "<label></stack>                      | MARKUP_BROKEN   | 1 | 8",
            "<!DOCTYPE a><label/>                 | MARKUP_BROKEN   | 1 | 2",
            "<?xml version='1.0'?><label/>        | MARKUP_BROKEN   | 1 | 2",
            "<label>&secret;</label>              | MARKUP_BROKEN   | 1 | 8",
            "글자만                                | MARKUP_BROKEN   | 1 | 1",
            "' '                                  | MARKUP_EMPTY    | 1 | 1",
        ],
    )
    fun `잘못된 마크업은 위치와 함께 거절한다`(
        body: String,
        rule: String,
        line: String,
        column: String,
    ) {
        val rejected = write(flow(space()), 1, screen("b", SCREEN_B), screen("a", body))

        assertThat(rejected.path("findings")).isEqualTo(json("""[{"op":1,"rule":"$rule","at":"a","values":["$line","$column"]}]"""))
    }

    @Test
    fun `모양의 거절은 부품과 줄과 칸을 알려 주고 모양을 빼고 고치면 있던 모양이 남는다`() {
        val space = space()
        val label = mapOf("id" to "label", "role" to "body", "name" to "글", "use" to "쓸 때", "avoid" to "쓰지 않을 때")
        val text = label + ("inputs" to listOf(mapOf("name" to "text", "type" to "text")))

        fun put(
            base: Int,
            part: Map<String, Any>,
        ) = agent.call("write", "kit" to space, "base" to base, "opId" to opId(), "ops" to listOf(mapOf("part" to part)))

        val refused = put(1, text + ("look" to mapOf("html" to "<p onclick=\"x\">{{text}}</p>", "css" to "p { color: red }")))

        assertThat(refused.path("findings"))
            .isEqualTo(
                json(
                    """[{"op":0,"rule":"ATTRIBUTE_NOT_ALLOWED","at":"label/html","values":["1","4","onclick"]},
                    {"op":0,"rule":"VALUE_NOT_ALLOWED","at":"label/css","values":["1","5","red"]}]""",
                ),
            )
        assertThat(put(1, text).has("left")).isFalse()
        assertThat(put(2, label).path("findings"))
            .isEqualTo(json("""[{"op":0,"rule":"LOOK_INPUT_UNKNOWN","at":"label/html","values":["1","4","text"]}]"""))
    }

    @Test
    fun `반영하지 않을 값은 버리지 않고 어디에 적어야 하는지 알려 준다`() {
        val space = space()
        val flow = flow(space)
        val ops = "ops" to listOf(mapOf("frame" to "phone"))

        fun refused(vararg input: Pair<String, Any?>) =
            agent.call("write", "opId" to opId(), *input).let { "${it.path("at").asString()} ${it.path("values").path(0).asString()}" }

        assertThat(refused("flow" to flow, "base" to 1, "title" to "새 제목", ops)).isEqualTo("title manage rename")
        assertThat(refused("flow" to flow, "base" to 1, "path" to "new", ops)).isEqualTo("path manage move")
        assertThat(refused("space" to space, "path" to "p", "title" to "t", "base" to 1, ops)).isEqualTo("base space")
        assertThat(refused("kit" to space, "flow" to flow, "base" to 1, ops)).isEqualTo("flow kit")
        assertThat(refused("flow" to flow, "base" to 1, "ops" to emptyList<Any>())).isEqualTo("ops 1-500 ops")
        assertThat(version(flow)).isEqualTo(1)
    }

    @Test
    fun `노드에는 이름이 있어야 한다`() {
        val flow = flow(space())

        fun name(vararg name: Pair<String, String>) = write(flow, 1, mapOf("node" to mapOf("id" to "x", "kind" to "end") + name))

        assertThat(name()).isEqualTo(json("""{"error":"invalid","at":"ops/0/node/name","values":["string"]}"""))
        assertThat(name("name" to " ").path("findings")).isEqualTo(json("""[{"op":0,"rule":"NAME_MISSING","at":"x"}]"""))
    }

    @Test
    fun `발행하지 않은 버전은 쓸 수 없다`() {
        val flow = flow(space())

        for (version in listOf(2, 0, -7)) {
            assertThat(write(flow, 1, mapOf("use_kit" to version)).path("findings"))
                .isEqualTo(json("""[{"op":0,"rule":"KIT_MISSING","values":["$version"]}]"""))
        }
    }

    @Test
    fun `디자인 시스템을 올리면 이전 버전으로 그린 화면도 다시 검사한다`() {
        val space = space()
        val flow = flow(space, screen("a", SCREEN_A))
        agent.ok(
            "write",
            "kit" to space,
            "base" to 1,
            "opId" to opId(),
            "ops" to listOf(mapOf("drop" to mapOf("part" to "label")), mapOf("publish" to true)),
        )

        assertThat(write(flow, 1, mapOf("use_kit" to "latest")).path("findings"))
            .isEqualTo(json("""[{"op":0,"rule":"UNKNOWN_PART","at":"a/title","values":["label"]}]"""))
        assertThat(agent.ask(flow, "q" to "status").path("kit").intValue()).isEqualTo(1)
    }

    @Test
    fun `요소 하나만 고치고 상태에서는 부품 상태를 바꾼다`() {
        val state =
            mapOf(
                "node" to
                    mapOf(
                        "id" to "a-busy",
                        "kind" to "state",
                        "name" to "보내는 중",
                        "of" to "a",
                        "state" to "submitting",
                        "go" to listOf(mapOf("id" to "sent", "to" to "b", "by" to "system")),
                    ),
            )
        val enter =
            mapOf("node" to mapOf("id" to "a", "name" to "a", "kind" to "screen", "go" to listOf(mapOf("id" to "next", "to" to "a-busy"))))
        val busy = mapOf("state" to "a-busy", "changes" to listOf(mapOf("set" to "go", "state" to "busy")))
        val flow = flow(space())
        check(write(flow, 1, state, enter, screen("a", SCREEN_A), busy).path("version").intValue() == 2)

        val saved = write(flow, 2, mapOf("set" to "a/go", "inputs" to mapOf("label" to "계속", "wide" to true), "state" to "disabled"))

        assertThat(saved.path("version").intValue()).isEqualTo(3)
        assertThat(agent.ask(flow, "q" to "screen", "node" to "a", "el" to "go").path("body").asString())
            .isEqualTo("""<button el="go" wide go="next" state="disabled">계속</button>""")
        assertThat(agent.ask(flow, "q" to "screen", "node" to "a-busy"))
            .isEqualTo(json("""{"changes":[{"set":"go","state":"busy"}]}"""))
        assertThat(
            agent.ask(flow, "q" to "rows", "node" to "a-busy").path("rows").path(2),
        ).isEqualTo(json("""["go","button","계속","next"]"""))
    }

    @Test
    fun `모르는 이름과 값은 자리와 함께 알려 준다`() {
        val flow = flow(space())

        fun at(op: Map<String, Any?>) = write(flow, 1, op).path("at").asString()

        assertThat(at(mapOf("nod" to mapOf("id" to "x")))).isEqualTo("ops/0")
        assertThat(at(mapOf("node" to mapOf("id" to "x", "kind" to "page")))).isEqualTo("ops/0/node/kind")
        assertThat(at(mapOf("node" to mapOf("id" to "x", "kind" to "screen", "color" to "red")))).isEqualTo("ops/0/node/color")
        assertThat(at(mapOf("set" to "a", "inputs" to mapOf("x" to "y")))).isEqualTo("ops/0/set")
        val noOpId = agent.call("write", "flow" to flow, "base" to 1, "ops" to listOf(mapOf("frame" to "phone")))
        assertThat(noOpId.path("at").asString()).isEqualTo("opId")
    }
}

package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class McpWriteTest : McpTest() {
    @Test
    fun `읽은 뒤에 다른 곳이 바뀌었으면 지금 버전 위에 적용한다`() {
        val flow = flow(space())
        assertThat(write(flow, 1, screen("a", SCREEN_A)).path("version").intValue()).isEqualTo(2)

        val second = write(flow, 1, screen("b", SCREEN_B))

        assertThat(second.path("version").intValue()).isEqualTo(3)
        assertThat(second.path("stage").asString()).isEqualTo("complete")
    }

    @Test
    fun `읽은 뒤에 같은 대상이 바뀌었으면 아무것도 적용하지 않고 지금 값을 돌려준다`() {
        val flow = flow(space())
        write(flow, 1, screen("a", SCREEN_A))

        val conflict = write(flow, 1, screen("b", SCREEN_B), screen("a", "<label>덮어쓰기</label>"))

        assertThat(conflict).isEqualTo(json("""{"error":"conflict","version":2,"current":[{"at":"a","body":${quoted(SCREEN_A)}}]}"""))
        assertThat(agent.ask(flow, "q" to "status").path("total").intValue()).isEqualTo(1)
    }

    @Test
    fun `참조하는 노드가 지워졌거나 바뀌었어도 충돌로 알린다`() {
        val flow = flow(space())
        write(flow, 1, mapOf("drop" to "b"), node("a", "screen", "next" to "end"))

        val conflict = write(flow, 1, node("c", "screen", "to-b" to "b"), mapOf("use_kit" to 1))

        assertThat(conflict.path("current")).isEqualTo(json("""[{"node":"b","gone":true}]"""))
    }

    @Test
    fun `읽은 버전을 적지 않거나 없는 버전을 적으면 거절한다`() {
        val flow = flow(space())
        val ops = listOf(screen("a", SCREEN_A))
        val expected = json("""{"error":"base_required","version":1}""")

        assertThat(agent.call("write", "flow" to flow, "opId" to opId(), "ops" to ops)).isEqualTo(expected)
        assertThat(write(flow, 9, ops[0])).isEqualTo(expected)
        assertThat(write(flow, 0, ops[0])).isEqualTo(expected)
    }

    @Test
    fun `응답을 잃고 다시 보내면 저장하지 않고 처음 결과를 돌려준다`() {
        val flow = flow(space())
        val request = arrayOf("flow" to flow, "base" to 1, "opId" to opId(), "ops" to listOf(screen("a", SCREEN_A)))

        val first = agent.ok("write", *request)
        write(flow, 2, screen("b", SCREEN_B))
        val again = agent.ok("write", *request)

        assertThat(again).isEqualTo(first)
        assertThat(version(flow)).isEqualTo(3)
        val other = request.toMap() + ("ops" to listOf(screen("a", "<label>다른 내용</label>")))
        assertThat(agent.call("write", *other.toList().toTypedArray())).isEqualTo(json("""{"error":"op_reused"}"""))
    }

    @Test
    fun `새 흐름도 다시 보내면 하나만 만든다`() {
        val request = arrayOf("space" to space(), "path" to "same", "title" to "하나", "opId" to opId(), "ops" to graph)

        val created = List(2) { agent.ok("write", *request).path("id").asString() }

        assertThat(created.distinct()).hasSize(1)
        val taken = agent.call("write", *(request.toMap() + ("opId" to opId())).toList().toTypedArray())
        assertThat(taken).isEqualTo(json("""{"error":"taken","at":"path"}"""))
    }

    @Test
    fun `거절된 요청은 고쳐서 같은 opId로 다시 보낼 수 있다`() {
        val flow = flow(space())
        val opId = opId()

        fun send(body: String) = agent.call("write", "flow" to flow, "base" to 1, "opId" to opId, "ops" to listOf(screen("a", body)))

        assertThat(send("<ghost/>").path("error").asString()).isEqualTo("rejected")
        assertThat(send(SCREEN_A).path("version").intValue()).isEqualTo(2)
    }

    @Test
    fun `같은 요청이 동시에 들어와도 한 번만 저장한다`() {
        val flow = flow(space())
        val request = arrayOf("flow" to flow, "base" to 1, "opId" to opId(), "ops" to listOf(screen("a", SCREEN_A)))

        val answers = together(List(4) { { agent.ok("write", *request) } })

        assertThat(answers.distinct()).hasSize(1)
        assertThat(version(flow)).isEqualTo(2)
    }

    @Test
    fun `서로 다른 화면을 동시에 저장하면 둘 다 남는다`() {
        val flow = flow(space())

        val answers = together(listOf({ write(flow, 1, screen("a", SCREEN_A)) }, { write(flow, 1, screen("b", SCREEN_B)) }))

        assertThat(answers.map { it.path("version").intValue() }).containsExactlyInAnyOrder(2, 3)
        assertThat(agent.ask(flow, "q" to "status").path("stage").asString()).isEqualTo("complete")
    }

    @Test
    fun `판정만 하면 저장하지 않고 이어서 저장하면 같은 판정이 나온다`() {
        val flow = flow(space())
        val request = arrayOf("flow" to flow, "base" to 1, "ops" to listOf(screen("a", SCREEN_A)))

        val judged = agent.ok("write", *request, "dryRun" to true)

        assertThat(judged).isEqualTo(json("""{"stage":"screens","left":1,"dry_run":true}"""))
        assertThat(version(flow)).isEqualTo(1)
        val saved = agent.ok("write", *request, "opId" to opId())
        assertThat(saved).isEqualTo(json("""{"version":2,"stage":"screens","left":1}"""))
        val refused = agent.call("write", "flow" to flow, "base" to 2, "ops" to listOf(screen("b", "<ghost/>")), "dryRun" to true)
        assertThat(refused.path("error").asString()).isEqualTo("rejected")
    }

    @Test
    fun `볼 수 없는 스페이스와 흐름은 없는 것과 똑같이 답한다`() {
        val space = space()
        val flow = flow(space)
        val stranger = McpClient(port, spaces = setOf(UUID.randomUUID()))
        val ghost = UUID.randomUUID().toString()

        for ((hidden, missing) in listOf(flow to ghost, space to "no-such-space")) {
            val key = if (hidden == flow) "flow" else "space"
            val ask = "ask" to listOf(mapOf("q" to "status"))
            assertThat(stranger.text("read", mapOf(key to hidden, ask))).isEqualTo(stranger.text("read", mapOf(key to missing, ask)))
        }
        val write = mapOf("base" to 1, "opId" to "x", "ops" to listOf(screen("a", SCREEN_A)))
        assertThat(stranger.text("write", write + ("flow" to flow))).isEqualTo("""{"error":"not_found","at":"flow"}""")
        assertThat(
            stranger.text("write", write + ("kit" to space) + ("ops" to listOf(mapOf("publish" to true)))),
        ).isEqualTo("""{"error":"not_found","at":"space"}""")
        assertThat(stranger.ok("find").path("spaces").size() + stranger.ok("find").path("flows").size()).isZero()
    }

    @Test
    fun `권한을 잃은 뒤에는 다시 보내도 처음 결과를 돌려주지 않는다`() {
        val flow = flow(space())
        val other = McpClient(port)
        val request = arrayOf("flow" to flow, "base" to 1, "opId" to opId(), "ops" to listOf(screen("a", SCREEN_A)))
        other.ok("write", *request)

        other.narrow(CallerPermission.EDIT, setOf(UUID.randomUUID()))

        assertThat(other.call("write", *request)).isEqualTo(json("""{"error":"not_found","at":"flow"}"""))
    }

    @Test
    fun `읽기만 하는 요청자는 고칠 수 없다`() {
        val space = space()
        val flow = flow(space)
        val reader = McpClient(port, CallerPermission.COMMENT)
        val forbidden = json("""{"error":"forbidden"}""")

        assertThat(reader.ask(flow, "q" to "status").path("stage").asString()).isEqualTo("screens")
        assertThat(
            reader.call("write", "flow" to flow, "base" to 1, "opId" to "x", "ops" to listOf(screen("a", SCREEN_A))),
        ).isEqualTo(forbidden)
        assertThat(
            reader.call("write", "kit" to space, "base" to 1, "opId" to "y", "ops" to listOf(mapOf("publish" to true))),
        ).isEqualTo(forbidden)
        assertThat(reader.call("manage", "action" to "trash", "flow" to flow)).isEqualTo(forbidden)
        assertThat(version(flow)).isEqualTo(1)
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
    fun `발행하지 않은 버전은 쓸 수 없다`() {
        val flow = flow(space())

        for (version in listOf(2, 0, -7)) {
            assertThat(write(flow, 1, mapOf("use_kit" to version)).path("findings"))
                .isEqualTo(json("""[{"op":0,"rule":"KIT_MISSING","values":["$version"]}]"""))
        }
    }

    @Test
    fun `디자인 시스템 초안을 읽은 뒤에 바뀌었으면 고치려던 것의 지금 값을 돌려준다`() {
        val space = space()
        val token = mapOf("name" to "color", "kind" to "color", "value" to "#000", "usage" to "글자")

        fun kit(
            base: Int,
            vararg ops: Map<String, Any?>,
        ) = agent.call("write", "kit" to space, "base" to base, "opId" to opId(), "ops" to ops.toList())

        assertThat(kit(1, mapOf("token" to token))).isEqualTo(json("""{"version":2,"released":1,"left":0}"""))
        assertThat(kit(1, mapOf("drop" to mapOf("token" to "color")), mapOf("drop" to mapOf("part" to "ghost"))))
            .isEqualTo(
                json(
                    """{"error":"conflict","version":2,"current":[{"token":${McpClient.json.writeValueAsString(
                        token,
                    )}},{"part":"ghost","gone":true}]}""",
                ),
            )
        val refused = kit(2, mapOf("drop" to mapOf("token" to "radius")), mapOf("publish" to true))
        assertThat(refused.path("findings")).isEqualTo(json("""[{"op":1,"rule":"TOKEN_MISSING","values":["RADIUS"]}]"""))
        assertThat(kit(2, mapOf("publish" to true)).path("released").intValue()).isEqualTo(2)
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
                        "of" to "a",
                        "state" to "submitting",
                        "go" to listOf(mapOf("id" to "sent", "to" to "b", "by" to "system")),
                    ),
            )
        val enter = mapOf("node" to mapOf("id" to "a", "kind" to "screen", "go" to listOf(mapOf("id" to "next", "to" to "a-busy"))))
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
        assertThat(
            at(mapOf("state" to "a", "changes" to listOf(mapOf("set" to "x", "inputs" to mapOf("y" to null))))),
        ).isEqualTo("ops/0/changes/0/inputs/y")
        val noOpId = agent.call("write", "flow" to flow, "base" to 1, "ops" to listOf(mapOf("frame" to "phone")))
        assertThat(noOpId.path("at").asString()).isEqualTo("opId")
    }

    private fun version(flow: String): Int =
        agent.ok("read", "flow" to flow, "ask" to listOf(mapOf("q" to "status"))).path("version").intValue()

    private fun json(text: String): JsonNode = McpClient.json.readTree(text)

    private fun quoted(text: String): String = McpClient.json.writeValueAsString(text)

    private fun together(actions: List<() -> JsonNode>): List<JsonNode> =
        Executors.newFixedThreadPool(actions.size).use { pool -> pool.invokeAll(actions.map { Callable(it) }).map { it.get() } }
}

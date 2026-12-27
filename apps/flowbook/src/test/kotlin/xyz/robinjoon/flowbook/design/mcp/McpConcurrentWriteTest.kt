package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.access.flow.json
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.entries
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.flow.screen
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class McpConcurrentWriteTest : McpTest() {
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
    fun `읽은 버전을 적지 않은 것과 없는 버전을 적은 것을 구별해 거절한다`() {
        val flow = flow(space())
        val ops = listOf(screen("a", SCREEN_A))
        val unknown = json("""{"error":"base_unknown","version":1}""")

        assertThat(agent.call("write", "flow" to flow, "opId" to opId(), "ops" to ops))
            .isEqualTo(json("""{"error":"base_required","version":1}"""))
        assertThat(write(flow, 9, ops[0])).isEqualTo(unknown)
        assertThat(write(flow, 0, ops[0])).isEqualTo(unknown)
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
    fun `이름을 적은 순서만 바뀐 요청은 같은 요청이다`() {
        val flow = flow(space())
        val opId = opId()
        val op = screen("a", SCREEN_A)

        val first = agent.ok("write", "flow" to flow, "base" to 1, "opId" to opId, "ops" to listOf(op))
        val again =
            agent.ok(
                "write",
                "ops" to listOf(op.entries.reversed().associate { it.toPair() }),
                "opId" to opId,
                "base" to 1,
                "flow" to flow,
            )

        assertThat(again).isEqualTo(first)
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
    fun `읽은 뒤에 새로 이어진 노드를 모르고 지우면 충돌로 알린다`() {
        val flow = flow(space())
        write(flow, 1, node("c", "screen", "to-b" to "b"))

        val conflict = write(flow, 1, mapOf("drop" to "b"), node("a", "screen", "next" to "end"))

        assertThat(conflict.path("error").asString()).isEqualTo("conflict")
        assertThat(conflict.path("current").values().map { it.path("node").path("id").asString() }).containsExactly("c")
        // 처음부터 가리키던 노드는 에이전트가 알고 지우는 것이다.
        val known = write(flow, 2, mapOf("frame" to "phone"))
        assertThat(write(flow, 2, mapOf("drop" to "b"), node("a", "screen", "next" to "end")).path("version").intValue())
            .isEqualTo(known.path("version").intValue() + 1)
    }

    @Test
    fun `같은 초안을 동시에 여러 번 발행해도 버전은 하나만 생긴다`() {
        val space = space()
        val token = mapOf("token" to mapOf("name" to "color", "kind" to "color", "value" to "#000", "usage" to "글자"))
        agent.ok("write", "kit" to space, "base" to 1, "opId" to opId(), "ops" to listOf(token))

        val answers =
            together(
                List(4) { { agent.ok("write", "kit" to space, "base" to 2, "opId" to opId(), "ops" to listOf(mapOf("publish" to true))) } },
            )

        assertThat(answers.map { it.path("released").intValue() }).containsOnly(2)
        assertThat(
            agent
                .ok("read", "space" to space, "ask" to listOf(mapOf("q" to "status")))
                .path("answers")
                .path(0)
                .path("released")
                .intValue(),
        ).isEqualTo(2)
    }

    @Test
    fun `서로 다른 화면을 동시에 저장하면 둘 다 남는다`() {
        val flow = flow(space())

        val answers = together(listOf({ write(flow, 1, screen("a", SCREEN_A)) }, { write(flow, 1, screen("b", SCREEN_B)) }))

        assertThat(answers.map { it.path("version").intValue() }).containsExactlyInAnyOrder(2, 3)
        assertThat(agent.ask(flow, "q" to "status").path("stage").asString()).isEqualTo("complete")
    }

    @Test
    fun `디자인 시스템 초안을 읽은 뒤에 바뀌었으면 고치려던 것의 지금 값을 돌려준다`() {
        val space = space()
        val token = mapOf("name" to "color", "kind" to "color", "value" to "#000", "usage" to "글자")

        fun kit(
            base: Int,
            vararg ops: Map<String, Any?>,
        ) = agent.call("write", "kit" to space, "base" to base, "opId" to opId(), "ops" to ops.toList())

        assertThat(kit(1, mapOf("token" to token))).isEqualTo(json("""{"version":2,"released":1}"""))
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

    private fun quoted(text: String): String = McpClient.json.writeValueAsString(text)
}

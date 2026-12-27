package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import java.util.UUID

class McpAccessTest : McpTest() {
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

    private fun version(flow: String): Int =
        agent.ok("read", "flow" to flow, "ask" to listOf(mapOf("q" to "status"))).path("version").intValue()

    private fun json(text: String): JsonNode = McpClient.json.readTree(text)
}

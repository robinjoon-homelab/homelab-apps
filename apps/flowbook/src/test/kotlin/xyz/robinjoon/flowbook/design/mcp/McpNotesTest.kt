package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import java.io.File
import java.util.UUID

class McpNotesTest : McpTest() {
    @Test
    fun `에이전트가 도구만 써서 메모 앱을 처음부터 완성까지 만든다`() {
        val remote = "git@github.com:notes/${UUID.randomUUID()}.git"
        assertThat(agent.ok("find", "remote" to remote).path("spaces").size()).isZero()
        agent.ok("read", "ask" to listOf("node", "kit").map { mapOf("q" to "grammar", "topic" to it) })
        val slug = "notes-${UUID.randomUUID()}"
        agent.ok("manage", "action" to "create_space", "name" to "메모", "slug" to slug, "remote" to remote, "opId" to "space")

        val kit = agent.ok("write", "kit" to slug, "base" to 0, "opId" to "kit", "ops" to NotesOps.kit)
        assertThat(kit.path("released").intValue()).isEqualTo(1)

        val created = agent.ok("write", "space" to slug, "path" to "notes", "title" to "메모 앱", "opId" to "graph", "ops" to NotesOps.graph)
        val flow = created.path("id").asString()
        assertThat(created.path("stage").asString()).isEqualTo("screens")

        agent.ok("read", "ask" to listOf("screen", "state").map { mapOf("q" to "grammar", "topic" to it) })
        val drawn = agent.ok("write", "flow" to flow, "base" to 1, "opId" to "screens", "ops" to NotesOps.screens)
        assertThat(drawn.path("stage").asString()).isEqualTo("screens")
        val done = agent.ok("write", "flow" to flow, "base" to 2, "opId" to "states", "ops" to NotesOps.states)
        assertThat(done.path("stage").asString()).isEqualTo("complete")

        val status = agent.ask(flow, "q" to "status")
        assertThat(status.path("total").intValue()).isZero()
        File("build/mcp-notes.txt").writeText("calls=${agent.calls} sent=${agent.sentBytes} received=${agent.receivedBytes}")
        assertStored(agent, flow)
        assertThat(
            agent
                .ok("find", "remote" to remote)
                .path("flows")
                .path(0)
                .path("stage")
                .asString(),
        ).isEqualTo("complete")
    }

    // 읽은 값을 그대로 다시 보낼 수 있어야 한다.
    private fun assertStored(
        agent: McpClient,
        flow: String,
    ) {
        val json = McpClient.json
        val nodes = agent.ask(flow, "q" to "graph").path("nodes")
        assertThat(nodes).isEqualTo(json.valueToTree(NotesOps.graph.drop(1).map { it["node"] }))
        for (op in NotesOps.screens + NotesOps.states) {
            val node = op["screen"] ?: op["state"]
            val body = agent.ask(flow, "q" to "screen", "node" to node)
            assertThat(body).isEqualTo(json.valueToTree(op - "screen" - "state"))
        }
    }
}

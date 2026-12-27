package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import java.util.UUID

class McpManageTest : McpTest() {
    @Test
    fun `스페이스는 모든 스페이스를 고칠 수 있는 연결만 만든다`() {
        val limited = McpClient(port, spaces = setOf(UUID.randomUUID()))
        val slug = "s-${UUID.randomUUID()}"
        val create = arrayOf("action" to "create_space", "name" to "새 곳", "slug" to slug)

        assertThat(limited.call("manage", *create)).isEqualTo(json("""{"error":"forbidden"}"""))
        assertThat(agent.ok("manage", *create).path("id").asString()).isNotBlank()
        assertThat(agent.call("manage", *create)).isEqualTo(json("""{"error":"taken","at":"slug"}"""))
        assertThat(agent.call("manage", "action" to "create_space", "name" to "새 곳", "slug" to "Bad Slug"))
            .isEqualTo(json("""{"error":"invalid","at":"slug"}"""))
    }

    @Test
    fun `스페이스 만들기도 다시 보내면 처음 결과를 돌려준다`() {
        val create = arrayOf("action" to "create_space", "name" to "새 곳", "slug" to "s-${UUID.randomUUID()}", "opId" to opId())

        assertThat(agent.ok("manage", *create)).isEqualTo(agent.ok("manage", *create))
    }

    @Test
    fun `이름과 경로를 바꿔도 버전은 그대로고 휴지통에 있으면 고칠 수 없다`() {
        val space = space()
        val flow = flow(space)
        agent.ok("manage", "action" to "rename", "flow" to flow, "name" to "새 제목")
        agent.ok("manage", "action" to "move", "flow" to flow, "path" to "moved/here")

        val row = agent.ok("find", "space" to space).path("flows").path(0)
        assertThat(listOf("title", "path", "version").map { row.path(it).asString() }).containsExactly("새 제목", "moved/here", "1")

        agent.ok("manage", "action" to "trash", "flow" to flow)
        assertThat(agent.ok("find", "space" to space).path("flows").size()).isZero()
        assertThat(agent.ok("find", "space" to space, "trashed" to true).path("flows").size()).isEqualTo(1)
        val trashed = json("""{"error":"trashed"}""")
        assertThat(write(flow, 1, screen("a", SCREEN_A))).isEqualTo(trashed)
        assertThat(agent.call("manage", "action" to "rename", "flow" to flow, "name" to "또")).isEqualTo(trashed)
        assertThat(agent.ask(flow, "q" to "status").path("stage").asString()).isEqualTo("screens")
    }

    @Test
    fun `휴지통에 있는 동안 경로를 다른 흐름이 쓰면 되살릴 수 없다`() {
        val space = space()
        val first = flow(space)
        val second = flow(space)
        agent.ok("manage", "action" to "move", "flow" to first, "path" to "same")
        assertThat(agent.call("manage", "action" to "move", "flow" to second, "path" to "same"))
            .isEqualTo(json("""{"error":"taken","at":"path"}"""))
        agent.ok("manage", "action" to "trash", "flow" to first)
        agent.ok("manage", "action" to "move", "flow" to second, "path" to "same")

        assertThat(agent.call("manage", "action" to "untrash", "flow" to first)).isEqualTo(json("""{"error":"taken","at":"path"}"""))
        agent.ok("manage", "action" to "move", "flow" to second, "path" to "other")
        agent.ok("manage", "action" to "untrash", "flow" to first)
        assertThat(agent.ok("find", "space" to space).path("flows").size()).isEqualTo(2)
    }

    @Test
    fun `이전 버전을 새 버전으로 되살리고 읽은 뒤에 바뀌었으면 거절한다`() {
        val flow = flow(space())
        write(flow, 1, screen("a", SCREEN_A))
        write(flow, 2, screen("a", "<label>바뀜</label>"))

        fun restore(
            version: Int,
            base: Int?,
        ) = agent.call("manage", "action" to "restore", "flow" to flow, "version" to version, "base" to base)

        assertThat(restore(2, 2)).isEqualTo(json("""{"error":"conflict","version":3}"""))
        assertThat(restore(2, null)).isEqualTo(json("""{"error":"base_required","version":3}"""))
        assertThat(restore(9, 3)).isEqualTo(json("""{"error":"not_found","at":"version"}"""))
        assertThat(restore(2, 3)).isEqualTo(json("""{"version":4,"stage":"screens","left":1}"""))
        assertThat(agent.ask(flow, "q" to "screen", "node" to "a").path("body").asString()).isEqualTo(SCREEN_A)
    }

    private fun json(text: String): JsonNode = McpClient.json.readTree(text)
}

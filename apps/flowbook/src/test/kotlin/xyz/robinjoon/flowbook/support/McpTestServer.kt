package xyz.robinjoon.flowbook.support

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.access.application.port.input.AgentCallerUseCase
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerKind
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.application.port.output.LiveConnections
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** 승인 절차를 거치지 않고 도구를 부를 수 있게 [McpClient]의 토큰을 아는 것으로 만든다. 토큰을 보는 보안 필터는 진짜다. */
@TestConfiguration(proxyBeanMethods = false)
class McpTestServer {
    @Bean
    @Primary
    fun testCallers(): AgentCallerUseCase =
        object : AgentCallerUseCase {
            override fun callerFor(token: String): Caller? = McpClient.caller(token)
        }

    @Bean
    @Primary
    fun testConnections(): LiveConnections =
        object : LiveConnections {
            override fun isLive(connection: UUID): Boolean = McpClient.caller(connection.toString()) != null
        }

    @Bean
    fun statementCounter(): StatementCounter = StatementCounter()
}

/** 에이전트 하나처럼 `/mcp`를 부르고 주고받은 양을 잰다. */
class McpClient(
    port: Int,
    permission: CallerPermission = CallerPermission.EDIT,
    spaces: Set<UUID>? = null,
) {
    private val address = URI("http://127.0.0.1:$port/mcp")
    private val connection = UUID.randomUUID()
    private val http = HttpClient.newHttpClient()

    var calls = 0
        private set
    var sentBytes = 0
        private set
    var receivedBytes = 0
        private set

    init {
        callers[connection.toString()] = Caller(CallerKind.AGENT, "owner", permission, spaces, connection, "test-agent")
    }

    /** 같은 연결의 권한만 바꾼다. */
    fun narrow(
        permission: CallerPermission,
        spaces: Set<UUID>?,
    ) {
        callers.computeIfPresent(connection.toString()) { _, caller -> caller.copy(permission = permission, spaces = spaces) }
    }

    /** 소유자가 이 연결을 회수한다. */
    fun revoke() {
        callers.remove(connection.toString())
    }

    fun request(
        method: String,
        params: Any,
    ): JsonNode {
        val body = json.writeValueAsString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to method, "params" to params))
        val request =
            HttpRequest
                .newBuilder(address)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("Authorization", "Bearer $connection")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200) { "HTTP ${response.statusCode()}: ${response.body()}" }
        return json.readTree(response.body()).also { check(!it.has("error")) { "$it" } }.path("result")
    }

    /** 도구가 답한 글을 그대로 돌려준다. */
    fun text(
        tool: String,
        arguments: Any,
    ): String {
        val result = request("tools/call", mapOf("name" to tool, "arguments" to arguments))
        check(result.path("content").size() == 1 && !result.has("structuredContent")) { "Unexpected result: $result" }
        val text =
            result
                .path("content")
                .path(0)
                .path("text")
                .asString()
        calls++
        sentBytes += json.writeValueAsBytes(arguments).size
        receivedBytes += text.toByteArray().size
        return text
    }

    fun call(
        tool: String,
        vararg arguments: Pair<String, Any?>,
    ): JsonNode = json.readTree(text(tool, mapOf(*arguments).filterValues { it != null }))

    /** 거절되면 그 자리에서 실패한다. */
    fun ok(
        tool: String,
        vararg arguments: Pair<String, Any?>,
    ): JsonNode = call(tool, *arguments).also { check(!it.has("error")) { "$tool: $it" } }

    /** 질문 하나의 답. */
    fun ask(
        flow: String,
        vararg question: Pair<String, Any?>,
    ): JsonNode = ok("read", "flow" to flow, "ask" to listOf(mapOf(*question))).path("answers").path(0)

    companion object {
        private val callers = ConcurrentHashMap<String, Caller>()
        val json: JsonMapper = JsonMapper.builder().build()

        fun caller(token: String): Caller? = callers[token]

        /** 이 요청자의 토큰을 준다. */
        fun register(caller: Caller): String = UUID.randomUUID().toString().also { callers[it] = caller }
    }
}

package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import xyz.robinjoon.flowbook.access.flow.json
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerKind
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers

/** MCP로 읽을 수 없는 요청에도 짧은 JSON-RPC 오류만 나가야 한다. */
class McpEnvelopeTest : McpTest() {
    private val http = HttpClient.newHttpClient()

    @Test
    fun `읽을 수 없는 요청에 클래스 이름이나 줄 번호를 내보내지 않는다`() {
        val nested = "[".repeat(5_000) + "]".repeat(5_000)
        val deepArguments = """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"find","arguments":$nested}}"""

        for (body in listOf("", "[]", "{", "1", "null", "secret-text", nested, deepArguments)) {
            val response = post(body)

            assertThat(response.statusCode()).describedAs(body.take(20)).isIn(400, 500)
            assertThat(response.body().length).isLessThanOrEqualTo(200)
            assertThat(json(response.body()).path("jsonrpc").asString()).isEqualTo("2.0")
            assertThat(json(response.body()).path("error").path("code").intValue()).isNegative()
            assertThat(response.body()).doesNotContain("stackTrace", "Exception", ".java", "io.modelcontextprotocol", "secret-text")
        }
    }

    @Test
    fun `인자를 객체로 적지 않아도 짧게 답한다`() {
        for (arguments in listOf("[]", "\"x\"", "3")) {
            val response = post("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"find","arguments":$arguments}}""")

            assertThat(response.body().length).isLessThanOrEqualTo(500)
            assertThat(response.body()).doesNotContain("stackTrace", ".java")
        }
    }

    @Test
    fun `2MB를 넘는 요청은 읽지 않고 한도와 함께 거절한다`() {
        val filler = "x".repeat(2 * 1024 * 1024)
        val response = post("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"find","arguments":{"text":"$filler"}}}""")

        assertThat(response.statusCode()).isEqualTo(413)
        assertThat(response.body()).isEqualTo(
            """{"jsonrpc":"2.0","id":null,"error":{"code":-32600,"message":"Request too large: at most 2097152 bytes"}}""",
        )
    }

    private fun post(body: String): HttpResponse<String> {
        val request =
            HttpRequest
                .newBuilder(URI("http://127.0.0.1:$port/mcp"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("Authorization", "Bearer ${McpClient.register(owner)}")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build()
        return http.send(request, HttpResponse.BodyHandlers.ofString())
    }

    private companion object {
        val owner = Caller(CallerKind.AGENT, "owner", CallerPermission.EDIT, client = "test-agent")
    }
}

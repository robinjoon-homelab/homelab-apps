package homelab.ai.internal

import com.openai.errors.OpenAIIoException
import homelab.ai.AiClient
import homelab.ai.AiException
import homelab.ai.AiFailure
import homelab.ai.AiOptions
import homelab.ai.AiPresets
import homelab.ai.AiRequest
import homelab.ai.ReasoningEffort
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.time.Duration
import java.util.concurrent.TimeUnit

internal class GatewayAiClientTest {
    private val server = MockWebServer()
    private val client: AiClient = GatewayAiClient(server.url("/v1").toString(), "local-test-only")

    @AfterEach
    fun close() {
        server.shutdown()
    }

    @ParameterizedTest
    @ValueSource(strings = ["fast", "smart", "claude-sonnet-5-5", "anthropic/new-model"])
    fun `preserves model and messages on the Claude compatible route`(model: String) {
        enqueue(CHAT)
        val options = AiOptions(ReasoningEffort.LOW, maxOutputTokens = 128)
        val result = client.generate(AiRequest(model, "요약 {raw}", "도우미", options))

        val body = requestBody("/v1/chat/completions")
        assertThat(body.path("model").asString()).isEqualTo(model)
        assertThat(body.path("reasoning_effort").asString()).isEqualTo("low")
        assertThat(body.path("max_completion_tokens").asInt()).isEqualTo(128)
        assertThat(body.at("/messages/0/content").asString()).isEqualTo("도우미")
        assertThat(body.at("/messages/1/content").asString()).isEqualTo("요약 {raw}")
        assertThat(result.text).isEqualTo("응답")
        assertThat(result.model).isEqualTo("claude-sonnet-5-5")
        assertThat(result.inputTokens).isEqualTo(7)
        assertThat(result.outputTokens).isEqualTo(3)
    }

    @ParameterizedTest
    @ValueSource(strings = ["research", "gpt-6.2-sol", "openai/new-model", "o3"])
    fun `uses Responses and does not carry web search or effort into the next request`(model: String) {
        enqueue(RESPONSE)
        enqueue(RESPONSE)
        val options = AiOptions(ReasoningEffort.HIGH, maxOutputTokens = 256, webSearch = true)
        val result = client.generate(AiRequest(model, "first", options = options))
        val body = requestBody("/v1/responses")
        assertThat(body.path("model").asString()).isEqualTo(model)
        assertThat(body.at("/reasoning/effort").asString()).isEqualTo("high")
        assertThat(body.at("/tools/0/type").asString()).isEqualTo("web_search")
        assertThat(body.path("max_output_tokens").asInt()).isEqualTo(256)
        assertThat(body.path("store").asBoolean()).isFalse()
        assertThat(body.path("input").toString()).contains("first")
        assertThat(result.text).isEqualTo("완료")
        assertThat(result.model).isEqualTo("gpt-6.2-sol")
        assertThat(result.inputTokens).isEqualTo(4)
        assertThat(result.outputTokens).isEqualTo(8)

        client.generate(AiRequest("research", "second"))
        val next = requestBody("/v1/responses")
        assertThat(next.has("reasoning")).isFalse()
        assertThat(next.has("max_output_tokens")).isFalse()
        assertThat(next.path("tools").size()).isZero()
        assertThat(next.path("input").toString()).contains("second").doesNotContain("first")
    }

    @ParameterizedTest
    @ValueSource(strings = ["gpt-4o-search-preview", "openai/gpt-4o-audio-preview-2024-12-17", "gpt-4o-mini-search-preview-2025-03-11"])
    fun `preserves the full id for chat only models and snapshots`(model: String) {
        enqueue(CHAT)
        client.generate(AiRequest(model, "요약"))
        assertThat(requestBody("/v1/chat/completions").path("model").asString()).isEqualTo(model)
    }

    @Test
    fun `chat specific option selects chat for a dual endpoint model`() {
        enqueue(CHAT)
        client.generate(AiRequest("openai/gpt-4.1", "문장", options = AiOptions(stopSequence = "END")))

        val body = requestBody("/v1/chat/completions")
        assertThat(body.path("model").asString()).isEqualTo("openai/gpt-4.1")
        assertThat(body.path("stop").toString()).contains("END")
    }

    @ParameterizedTest
    @ValueSource(ints = [429, 503])
    fun `a preset retries on the same route so the gateway selects the backup`(code: Int) {
        enqueue(ERROR, code)
        enqueue(CHAT)
        val result = client.generate(AiRequest(AiPresets.fast, "요약"))
        assertThat(result.model).isEqualTo("claude-sonnet-5-5")
        repeat(2) {
            assertThat(requestBody("/v1/chat/completions").path("model").asString()).isEqualTo("fast")
        }
    }

    @Test
    fun `stops after one preset retry and keeps only safe failure information`() {
        enqueue(ERROR, 429)
        enqueue(ERROR, 502)
        enqueue(CHAT)
        val failure = assertThrows<AiException> { client.generate(AiRequest("smart", "private-prompt")) }
        assertThat(failure.statusCode).isEqualTo(502)
        assertThat(failure.reason).isEqualTo(AiFailure.HTTP)
        assertThat(failure.stackTraceToString()).doesNotContain("private-prompt", "local-test-only")
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `does not repeat a direct request or a permanent preset failure`() {
        enqueue(ERROR, 503)
        enqueue(ERROR, 401)
        enqueue(CHAT)
        val unavailable = assertThrows<AiException> { client.generate(AiRequest("research", "text")) }
        val unauthorized = assertThrows<AiException> { client.generate(AiRequest("fast", "text")) }
        assertThat(unavailable.statusCode).isEqualTo(503)
        assertThat(unauthorized.statusCode).isEqualTo(401)
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `distinguishes empty filtered truncated and incomplete responses`() {
        enqueue(CHAT.replace("응답", " "))
        enqueue(CHAT.replace("stop", "content_filter"))
        enqueue(CHAT.replace("stop", "length"))
        enqueue(RESPONSE.replace("completed", "incomplete"))
        for (expected in listOf(AiFailure.EMPTY, AiFailure.FILTERED, AiFailure.TRUNCATED)) {
            val failure = assertThrows<AiException> { client.generate(AiRequest(AiPresets.smart, "text")) }
            assertThat(failure.reason).isEqualTo(expected)
        }
        val incomplete = assertThrows<AiException> { client.generate(AiRequest(AiPresets.research, "text")) }
        assertThat(incomplete.reason).isEqualTo(AiFailure.INCOMPLETE)
    }

    @ParameterizedTest
    @ValueSource(strings = ["smart", "research"])
    fun `applies timeout to one request and uses endpoint default on the next`(model: String) {
        val chat = model == AiPresets.smart
        val body = if (chat) CHAT else RESPONSE
        server.enqueue(MockResponse().setHeadersDelay(1, TimeUnit.SECONDS).setBody(body))
        enqueue(body)
        val options = AiOptions(timeout = Duration.ofMillis(200))
        val failure = assertThrows<AiException> { client.generate(AiRequest(model, "slow", options = options)) }
        assertThat(failure.reason).isEqualTo(AiFailure.TIMEOUT)
        assertThat(failure.statusCode).isNull()
        server.takeRequest(2, TimeUnit.SECONDS)

        client.generate(AiRequest(model, "next"))
        val next = requireNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        assertThat(next.getHeader("X-Stainless-Timeout")).isEqualTo(if (chat) "60" else "180")
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `interrupted IO is not necessarily a timeout`() {
        val interrupted = OpenAIIoException("request failed", InterruptedIOException("interrupted"))
        val expired = OpenAIIoException("request failed", SocketTimeoutException("Read timed out"))
        assertThat(interrupted.ioFailure()).isEqualTo(AiFailure.TRANSPORT)
        assertThat(expired.ioFailure()).isEqualTo(AiFailure.TIMEOUT)
    }

    @Test
    fun `a longer timeout applies to the individual research request`() {
        enqueue(RESPONSE)
        val options = AiOptions(timeout = Duration.ofMinutes(5))
        client.generate(AiRequest(AiPresets.research, "long", options = options))
        val request = requireNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        assertThat(request.getHeader("X-Stainless-Timeout")).isEqualTo("300")
        assertThat(request.getHeader("X-Stainless-Read-Timeout")).isEqualTo("300")
    }

    @Test
    fun `rejects invalid input and option conflicts before sending anything`() {
        assertThatIllegalArgumentException().isThrownBy { GatewayAiClient(server.url("/v1").toString(), " ") }
        assertThatIllegalArgumentException().isThrownBy { AiRequest("fast", " ") }
        assertThatIllegalArgumentException().isThrownBy { AiRequest("fast", "x", " ") }
        assertThatIllegalArgumentException().isThrownBy { AiOptions(maxOutputTokens = 0) }
        assertThatIllegalArgumentException().isThrownBy { AiOptions(stopSequence = "") }
        assertThatIllegalArgumentException().isThrownBy { AiOptions(webSearch = true, stopSequence = "end") }
        for (timeout in listOf(Duration.ZERO, Duration.ofNanos(1), Duration.ofDays(30))) {
            assertThatIllegalArgumentException().isThrownBy { AiOptions(timeout = timeout) }
        }
        for (name in listOf(" ", "openai/", "unknown/x", "openai/text-embedding-3-small", "gpt-image-1", "gpt-4o-realtime-preview")) {
            assertThatIllegalArgumentException().isThrownBy { client.generate(AiRequest(name, "x")) }
        }
        for (name in listOf("fast", "smart", "anthropic/claude", "gpt-audio")) {
            assertThatIllegalArgumentException().isThrownBy {
                client.generate(AiRequest(name, "x", options = AiOptions(webSearch = true)))
            }
        }
        for (name in listOf("research", "o3-pro", "openai/o3-pro-2025-06-10", "openai/codex-mini-latest")) {
            assertThatIllegalArgumentException().isThrownBy {
                client.generate(AiRequest(name, "x", options = AiOptions(stopSequence = "end")))
            }
        }
        assertThat(server.requestCount).isZero()
    }

    private fun enqueue(
        body: String,
        status: Int = 200,
    ) {
        server.enqueue(
            MockResponse().setResponseCode(status).addHeader("Content-Type", "application/json").setBody(body),
        )
    }

    private fun requestBody(path: String): JsonNode {
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.path).isEqualTo(path)
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer local-test-only")
        return JsonMapper.shared().readTree(request.body.readUtf8())
    }

    private companion object {
        const val ERROR = """{"error":{"message":"private-prompt local-test-only","type":"error"}}"""
        const val CHAT = """{
          "id":"chat-test","object":"chat.completion","created":1,"model":"claude-sonnet-5-5",
          "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"응답"}}],
          "usage":{"prompt_tokens":7,"completion_tokens":3,"total_tokens":10}
        }"""
        const val RESPONSE = """{
          "id":"resp_test","object":"response","created_at":1,"status":"completed","model":"gpt-6.2-sol",
          "output":[{"type":"message","id":"msg_test","role":"assistant","status":"completed",
                     "content":[{"type":"output_text","text":"완료","annotations":[]}]}],
          "usage":{"input_tokens":4,"output_tokens":8,"total_tokens":12}
        }"""
    }
}

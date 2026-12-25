package xyz.robinjoon.notionblog.blog.adapter.outbound.notion.client

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.notionblog.blog.application.port.output.source.RetryableSourceException
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class NotionRequestGateTest {
    private val server = MockWebServer()
    private val now = AtomicLong()
    private val gate = NotionRequestGate(now::get) { now.addAndGet(it) }
    private val client = NotionApiClient(server.url("/v1").toString(), "test-token", Duration.ofSeconds(2), Duration.ofSeconds(10), gate)

    @AfterEach
    fun stop() {
        server.shutdown()
    }

    @Test
    fun `shares header and body delays across retries pagination and different endpoints`() {
        server.enqueue(limit(429, "2").setBody("""{"additional_data":{"retry_after":"7"}}"""))
        server.enqueue(MockResponse().setResponseCode(529).setBody("""{"additional_data":{"retry_after":"3"}}"""))
        server.enqueue(page("""{"results":[],"has_more":true,"next_cursor":"next"}"""))
        server.enqueue(page())
        server.enqueue(page())

        assertThat(client.fetchSettingsRows("settings")).isEmpty()
        assertThat(client.fetchDirectBlockChildren("parent")).isEmpty()
        assertThat(server.requestCount).isEqualTo(5)
        assertThat(now.get()).isEqualTo(5_800_000_000L)
    }

    @Test
    fun `last failure prevents subsequent requests until the entire delay expires`() {
        server.enqueue(limit(429, "0"))
        server.enqueue(limit(529, "0"))
        server.enqueue(limit(429, "60"))
        server.enqueue(page())

        assertThatThrownBy { client.fetchSettingsRows("settings") }.isInstanceOf(RetryableSourceException::class.java)
        assertThatThrownBy { client.fetchDirectBlockChildren("parent") }.isInstanceOf(RetryableSourceException::class.java)
        assertThat(server.requestCount).isEqualTo(3)
        assertThat(now.get()).isEqualTo(800_000_000L)
        now.addAndGet(TimeUnit.SECONDS.toNanos(59))
        assertThat(client.fetchDirectBlockChildren("parent")).isEmpty()
        assertThat(now.get()).isEqualTo(60_800_000_000L)
    }

    @Test
    fun `does not retry a blocked public API request`() {
        val body = """{"code":"rate_limited","additional_data":{"rate_limit_reason":"public_api_request_blocked"}}"""
        server.enqueue(limit(429, "1").setBody(body))
        server.enqueue(page())
        assertThatThrownBy { client.fetchSettingsRows("settings") }.isInstanceOf(RetryableSourceException::class.java)
        assertThat(server.requestCount).isOne()
    }

    @ParameterizedTest
    @ValueSource(strings = ["-1", "invalid", "9223372036854775807", "99999999999999999999999"])
    fun `falls back to bounded jitter for invalid and missing delays`(header: String) {
        server.enqueue(limit(429, header).setBody("malformed"))
        server.enqueue(MockResponse().setResponseCode(529))
        server.enqueue(page())
        assertThat(client.fetchSettingsRows("settings")).isEmpty()
        assertThat(now.get()).isBetween(3_000_000_000L, 4_499_999_999L)
    }

    @Test
    fun `concurrent callers cannot burst even when the monotonic clock wraps`() {
        now.set(Long.MAX_VALUE - 1)
        val shared = NotionRequestGate(now::get) { now.addAndGet(it) }
        Executors.newFixedThreadPool(4).use { executor ->
            val starts = List(4) { executor.submit<Long> { shared.execute(Duration.ofSeconds(5)) { now.get() } } }
            val offsets = starts.map { it.get(5, TimeUnit.SECONDS) - (Long.MAX_VALUE - 1) }
            assertThat(offsets.sorted()).containsExactly(0L, 400_000_000L, 800_000_000L, 1_200_000_000L)
        }
    }

    @Test
    fun `nested collection preserves the shorter deadline and the shared server delay`() {
        server.enqueue(limit(429, "5"))
        server.enqueue(page())
        assertThatThrownBy {
            NotionCollectionDeadline.collect(Duration.ofSeconds(2)) { client.fetchSettingsRows("settings") }
        }.isInstanceOf(RetryableSourceException::class.java)
        assertThat(server.requestCount).isOne()
        assertThat(now.get()).isZero()
        assertThat(client.fetchDirectBlockChildren("parent")).isEmpty()
        assertThat(now.get()).isEqualTo(5_000_000_000L)
    }

    private fun limit(
        status: Int,
        seconds: String,
    ) = MockResponse().setResponseCode(status).setHeader("Retry-After", seconds)

    private fun page(body: String = """{"results":[],"has_more":false,"next_cursor":null}""") =
        MockResponse().setHeader("Content-Type", "application/json").setBody(body)
}

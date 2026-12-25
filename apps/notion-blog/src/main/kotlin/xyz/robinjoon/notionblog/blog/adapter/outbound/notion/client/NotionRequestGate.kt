package xyz.robinjoon.notionblog.blog.adapter.outbound.notion.client

import org.springframework.http.HttpHeaders
import org.springframework.web.client.RestClientResponseException
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.random.Random

/** 응답의 대기 지시를 다음 호출 전에 반영하도록 한 번에 한 요청만 전송한다. */
internal class NotionRequestGate(
    private val nanoTime: () -> Long = System::nanoTime,
    private val sleep: (Long) -> Unit = TimeUnit.NANOSECONDS::sleep,
) {
    private val lock = ReentrantLock(true)
    private var nextStart = nanoTime()
    private val mapper = JsonMapper.builder().build()
    private val failures = NotionFailureTranslator()

    fun <T> execute(
        timeout: Duration,
        request: (Duration) -> T,
    ): T {
        val deadline = nanoTime() + TimeUnit.NANOSECONDS.convert(timeout)
        var retries = 0
        while (true) {
            if (!lock.tryLock(remaining(deadline), TimeUnit.NANOSECONDS)) throw failures.collectionDeadlineExceeded()
            try {
                awaitStart(deadline)
                val budget = remaining(deadline)
                if (budget <= 0) throw failures.collectionDeadlineExceeded()
                return request(Duration.ofNanos(budget))
            } catch (failure: RestClientResponseException) {
                if (!scheduleRetry(failure, retries, deadline)) {
                    throw failure
                }
                retries++
            } finally {
                lock.unlock()
            }
        }
    }

    private fun remaining(deadline: Long): Long = minOf(deadline - nanoTime(), NotionCollectionDeadline.remaining())

    private fun awaitStart(deadline: Long) {
        var delay = nextStart - nanoTime()
        while (delay > 0) {
            if (delay >= remaining(deadline)) throw failures.collectionDeadlineExceeded()
            sleep(delay)
            delay = nextStart - nanoTime()
        }
        nextStart = nanoTime() + minimumInterval
    }

    private fun scheduleRetry(
        failure: RestClientResponseException,
        retries: Int,
        deadline: Long,
    ): Boolean {
        if (failure.statusCode.value() !in retryStatuses) return false
        val body = errorBody(failure)
        val details = body?.get("additional_data")
        val blocked = body?.optionalText("code") == BLOCKED || details?.optionalText("rate_limit_reason") == BLOCKED
        val header = failure.responseHeaders?.getFirst(HttpHeaders.RETRY_AFTER)
        val delay = retryDelay(header) ?: retryDelay(details?.optionalText("retry_after")) ?: backoff(retries)
        val now = nanoTime()
        val wait = maxOf(nextStart - now, delay)
        nextStart = now + wait
        return !blocked && retries < MAX_RETRIES && wait < remaining(deadline)
    }

    private fun retryDelay(value: String?): Long? {
        val seconds = value?.trim()?.takeIf { it.all { digit -> digit in '0'..'9' } }?.toIntOrNull() ?: return null
        return TimeUnit.SECONDS.toNanos(seconds.toLong())
    }

    private fun errorBody(failure: RestClientResponseException): JsonNode? =
        try {
            mapper.readTree(failure.responseBodyAsByteArray)
        } catch (exception: JacksonException) {
            failure.addSuppressed(exception)
            null
        }

    private fun backoff(retries: Int): Long {
        val base = TimeUnit.SECONDS.toNanos(1L shl retries)
        return base + Random.nextLong(base / 2)
    }

    private companion object {
        const val BLOCKED = "public_api_request_blocked"
        const val MAX_RETRIES = 2
        val minimumInterval = TimeUnit.MILLISECONDS.toNanos(400)
        val retryStatuses = setOf(429, 529)
    }
}

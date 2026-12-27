package xyz.robinjoon.tosstrading.trading.adapter.outbound.toss

import tools.jackson.core.JacksonException
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.tosstrading.trading.application.model.MarketDataException
import xyz.robinjoon.tosstrading.trading.application.model.MarketFailure
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal class TossHttp(
    private val origin: URI = URI.create(ORIGIN),
    private val timeout: Duration = Duration.ofSeconds(5),
) : AutoCloseable {
    init {
        // 운영 원점은 고정하고 모의 HTTP 서버만 루프백에서 허용한다.
        val local = origin.scheme == "http" && origin.host in setOf("localhost", "127.0.0.1", "[::1]")
        require(origin.toString() == ORIGIN || local)
    }

    private val client =
        HttpClient
            .newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()
    private val mapper =
        JsonMapper
            .builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .build()

    fun issue(keys: TossKeys): JsonNode {
        val form = "grant_type=client_credentials&client_id=${encoded(keys.clientId)}&client_secret=${encoded(keys.clientSecret)}"
        val request =
            request("/oauth2/token")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build()
        return exchange(request)
    }

    fun get(
        path: String,
        token: String,
    ): JsonNode {
        require(path.substringBefore('?') in setOf("market-calendar/US", "candles", "orderbook"))
        val request = request("/api/v1/$path").header("Authorization", "Bearer $token").GET().build()
        val body = exchange(request)
        return body.get("result")?.takeIf { it.isObject } ?: invalidResponse()
    }

    private fun request(path: String): HttpRequest.Builder =
        HttpRequest
            .newBuilder(origin.resolve(path))
            .timeout(timeout)
            .header("Accept", "application/json")

    private fun exchange(request: HttpRequest): JsonNode {
        val response = receive(request)
        return when (response.statusCode()) {
            200 -> parse(response.body())
            401 -> throw MarketDataException(MarketFailure.AUTHENTICATION)
            403 -> throw MarketDataException(MarketFailure.FORBIDDEN)
            429 -> throw MarketDataException(MarketFailure.RATE_LIMITED)
            in 500..599 -> throw MarketDataException(MarketFailure.UNAVAILABLE)
            else -> invalidResponse()
        }
    }

    private fun receive(request: HttpRequest): HttpResponse<ByteArray> {
        val handler = HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), 1_048_576)
        val response = client.sendAsync(request, handler)
        return try {
            // 헤더 도착 후 본문 전송이 멈춰도 대기 시간을 제한한다.
            response.get(timeout.toMillis(), TimeUnit.MILLISECONDS)
        } catch (failure: InterruptedException) {
            response.cancel(true)
            Thread.currentThread().interrupt()
            throw sanitizedFailure(MarketFailure.UNAVAILABLE, failure)
        } catch (failure: TimeoutException) {
            response.cancel(true)
            throw sanitizedFailure(MarketFailure.UNAVAILABLE, failure)
        } catch (failure: ExecutionException) {
            throw sanitizedFailure(MarketFailure.UNAVAILABLE, failure.cause ?: failure)
        }
    }

    private fun parse(bytes: ByteArray): JsonNode {
        val body =
            try {
                mapper.readTree(bytes)
            } catch (failure: JacksonException) {
                throw sanitizedFailure(MarketFailure.INVALID_RESPONSE, failure)
            }
        if (!body.isObject || body.has("error")) invalidResponse()
        return body
    }

    override fun close() {
        client.close()
    }

    private companion object {
        const val ORIGIN = "https://openapi.tossinvest.com"
    }
}

internal fun encoded(value: String): String = URLEncoder.encode(value, Charsets.UTF_8)

internal fun invalidResponse(): Nothing = throw MarketDataException(MarketFailure.INVALID_RESPONSE)

// 파서와 HTTP 예외에는 응답 원문이 들어갈 수 있어 원인의 종류와 발생 위치만 보존한다.
internal fun sanitizedFailure(
    reason: MarketFailure,
    cause: Throwable,
): MarketDataException {
    val diagnostic = IllegalStateException(cause.javaClass.name)
    diagnostic.stackTrace = cause.stackTrace
    return MarketDataException(reason).also { it.initCause(diagnostic) }
}

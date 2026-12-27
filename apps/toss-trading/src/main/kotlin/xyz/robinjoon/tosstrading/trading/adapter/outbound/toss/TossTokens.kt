package xyz.robinjoon.tosstrading.trading.adapter.outbound.toss

import tools.jackson.databind.JsonNode
import xyz.robinjoon.tosstrading.trading.application.model.MarketDataException
import xyz.robinjoon.tosstrading.trading.application.model.MarketFailure
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant

internal class TossTokens(
    private val clock: Clock,
    private val http: TossHttp,
) {
    private val clients = LinkedHashMap<String, Client>(16, 0.75f, true)

    fun get(
        keys: TossKeys,
        path: String,
    ): JsonNode {
        if (!valid(keys.clientId) || !valid(keys.clientSecret)) throw MarketDataException(MarketFailure.AUTHENTICATION)
        val client = client(keys.clientId)
        val token = client.token(keys)
        return try {
            http.get(path, token.value)
        } catch (failure: MarketDataException) {
            if (failure.reason == MarketFailure.AUTHENTICATION) client.reject(token)
            throw failure
        }
    }

    private fun valid(value: String): Boolean = value.isNotBlank() && value.none { it.isWhitespace() || it.isISOControl() }

    @Synchronized
    private fun client(id: String): Client {
        clients[id]?.let { return it }
        if (clients.size >= 256) clients.remove(clients.keys.first())
        return Client().also { clients[id] = it }
    }

    // 재발급 시 직전 토큰이 즉시 폐기되므로 같은 클라이언트의 발급만 직렬화한다.
    private inner class Client {
        private var active: Token? = null
        private var blocked: Blocked? = null

        @Synchronized
        fun token(keys: TossKeys): Token {
            val now = clock.instant()
            val fingerprint = MessageDigest.getInstance("SHA-256").digest(keys.clientSecret.toByteArray())
            active?.takeIf { it.matches(fingerprint, now) }?.let { return it }
            blocked?.takeIf { it.matches(fingerprint, now) }?.let { throw MarketDataException(it.reason) }
            val fresh =
                try {
                    val response = http.issue(keys)
                    active = null
                    parseToken(response, fingerprint, now)
                } catch (failure: MarketDataException) {
                    blocked = Blocked(fingerprint, clock.instant().plusSeconds(30), failure.reason)
                    throw failure
                }
            active = fresh
            blocked = null
            return fresh
        }

        @Synchronized
        fun reject(token: Token) {
            // 이전 요청의 늦은 401이 교체된 키의 토큰을 폐기하지 않도록 한다.
            if (active === token) {
                active = null
                blocked = Blocked(token.fingerprint, clock.instant().plusSeconds(30), MarketFailure.AUTHENTICATION)
            }
        }
    }

    private fun parseToken(
        body: JsonNode,
        fingerprint: ByteArray,
        now: Instant,
    ): Token {
        if (body.text("token_type") != "Bearer") invalidResponse()
        val token = body.text("access_token")
        if (!token.matches(Regex("[A-Za-z0-9._~+/=-]+"))) invalidResponse()
        val lifetime = body.path("expires_in")
        if (!lifetime.isIntegralNumber || !lifetime.canConvertToLong()) invalidResponse()
        val seconds = lifetime.longValue()
        if (seconds !in 1..(Instant.MAX.epochSecond - now.epochSecond)) invalidResponse()
        return Token(token, fingerprint, now.plusSeconds(seconds - minOf(seconds / 10, 60)))
    }

    private class Token(
        val value: String,
        val fingerprint: ByteArray,
        private val expires: Instant,
    ) {
        fun matches(
            secret: ByteArray,
            now: Instant,
        ): Boolean = now < expires && MessageDigest.isEqual(fingerprint, secret)
    }

    private class Blocked(
        private val fingerprint: ByteArray,
        private val until: Instant,
        val reason: MarketFailure,
    ) {
        fun matches(
            secret: ByteArray,
            now: Instant,
        ): Boolean = now < until && MessageDigest.isEqual(fingerprint, secret)
    }
}

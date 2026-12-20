package xyz.robinjoon.mailbox.delivery.adapter.inbound.web

import org.springframework.core.env.Environment
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private val identities = mapOf("DOT" to "dot", "MUSE" to "muse", "PICKLE" to "pickle", "RELAY" to MAC)
private val bearerKey = Regex("[A-Za-z0-9._~+/-]{32,}=*")

internal class MailboxAuthKeys(
    environment: Environment,
) {
    private val keys = identities.mapKeys { "MAILBOX_${it.key}_KEY" }
    private val credentials = load(environment)

    private fun load(environment: Environment): Map<String, ByteArray> {
        val values =
            keys.mapValues { (name, _) ->
                val value = environment.getProperty(name)
                require(value != null && bearerKey.matches(value)) { "잘못되었거나 누락된 설정 $name" }
                value
            }
        require(values.values.distinct().size == keys.size) { "인증 키를 공유할 수 없습니다." }
        return keys.entries.associate { (name, agent) -> agent to values.getValue(name).toByteArray() }
    }

    fun identify(header: String?): String? {
        if (header == null || !header.startsWith("Bearer ", ignoreCase = true)) return null
        val candidate = header.substringAfter(' ').toByteArray()
        return credentials.filterValues { MessageDigest.isEqual(it, candidate) }.keys.singleOrNull()
    }
}

internal class MailboxAuthLimit {
    private val calls = mutableMapOf<String, ArrayDeque<Long>>()

    @Synchronized
    fun retryAfter(
        agent: String,
        now: Long = System.nanoTime(),
    ): Long {
        val window = TimeUnit.MINUTES.toNanos(1)
        val times = calls.getOrPut(agent) { ArrayDeque() }
        while (times.isNotEmpty() && now - times.first() >= window) times.removeFirst()
        if (times.size >= 60) return TimeUnit.NANOSECONDS.toSeconds(window - (now - times.first()) - 1) + 1
        times.addLast(now)
        return 0
    }
}

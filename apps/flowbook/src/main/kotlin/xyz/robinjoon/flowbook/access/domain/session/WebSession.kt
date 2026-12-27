package xyz.robinjoon.flowbook.access.domain.session

import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.domain.AggregateRoot
import java.time.Duration
import java.time.Instant

/** 브라우저 하나의 로그인. 마지막으로 쓴 뒤 30일이 지나면 끝난다. */
@AggregateRoot
@ConsistentCopyVisibility
data class WebSession private constructor(
    val tokenHash: TokenHash,
    val login: String,
    val startedAt: Instant,
    val lastUsedAt: Instant,
) {
    fun acceptsAt(at: Instant): Boolean = at < lastUsedAt.plus(idleLimit)

    /** 요청마다 쓰지 않도록 하루에 한 번만 늘린다. 늘릴 때가 아니면 null이다. */
    fun renewedAt(at: Instant): WebSession? = if (Duration.between(lastUsedAt, at) < renewalInterval) null else copy(lastUsedAt = at)

    companion object {
        val idleLimit: Duration = Duration.ofDays(30)
        private val renewalInterval: Duration = Duration.ofDays(1)

        fun start(
            tokenHash: TokenHash,
            login: String,
            at: Instant,
        ): WebSession = WebSession(tokenHash, login, at, at)

        fun restore(
            tokenHash: TokenHash,
            login: String,
            startedAt: Instant,
            lastUsedAt: Instant,
        ): WebSession = WebSession(tokenHash, login, startedAt, lastUsedAt)
    }
}

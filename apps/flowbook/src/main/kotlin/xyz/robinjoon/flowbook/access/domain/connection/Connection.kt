package xyz.robinjoon.flowbook.access.domain.connection

import xyz.robinjoon.flowbook.access.domain.InvalidAccessException
import xyz.robinjoon.flowbook.domain.AggregateRoot
import java.time.Duration
import java.time.Instant

@AggregateRoot
@ConsistentCopyVisibility
data class Connection private constructor(
    val id: ConnectionId,
    val delegation: Delegation,
    val term: ConnectionTerm,
    val credentials: Credentials,
) {
    fun isActiveAt(at: Instant): Boolean = term.revokedAt == null && at < term.expiresAt

    fun acceptsAccessAt(at: Instant): Boolean = isActiveAt(at) && at < credentials.accessExpiresAt

    /** 이미 회수한 연결은 처음 회수한 시각을 지킨다. */
    fun revoke(at: Instant): Connection = if (term.revokedAt != null) this else copy(term = term.copy(revokedAt = at))

    /** 갱신해도 연결 기간은 늘지 않는다. */
    fun rotate(
        credentials: Credentials,
        at: Instant,
    ): Connection {
        if (!isActiveAt(at)) throw InvalidAccessException("an inactive connection cannot get new tokens")
        return copy(term = term.copy(lastUsedAt = at), credentials = bounded(credentials, term))
    }

    /** 요청마다 쓰지 않도록 1분에 한 번만 사용 시각을 남긴다. */
    fun shouldRecordUseAt(at: Instant): Boolean = term.lastUsedAt?.let { Duration.between(it, at) >= useResolution } ?: true

    companion object {
        val lifetime: Duration = Duration.ofDays(90)
        private val useResolution: Duration = Duration.ofMinutes(1)

        fun issue(
            id: ConnectionId,
            delegation: Delegation,
            credentials: Credentials,
            at: Instant,
        ): Connection {
            val term = ConnectionTerm(createdAt = at, expiresAt = at.plus(lifetime), revokedAt = null, lastUsedAt = at)
            return Connection(id, delegation, term, bounded(credentials, term))
        }

        fun restore(
            id: ConnectionId,
            delegation: Delegation,
            term: ConnectionTerm,
            credentials: Credentials,
        ): Connection = Connection(id, delegation, term, credentials)

        private fun bounded(
            credentials: Credentials,
            term: ConnectionTerm,
        ): Credentials = credentials.copy(accessExpiresAt = minOf(credentials.accessExpiresAt, term.expiresAt))
    }
}

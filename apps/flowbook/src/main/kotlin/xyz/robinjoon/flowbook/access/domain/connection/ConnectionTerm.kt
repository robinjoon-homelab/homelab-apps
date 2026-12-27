package xyz.robinjoon.flowbook.access.domain.connection

import java.time.Instant

data class ConnectionTerm(
    val createdAt: Instant,
    val expiresAt: Instant,
    val revokedAt: Instant?,
    val lastUsedAt: Instant?,
)

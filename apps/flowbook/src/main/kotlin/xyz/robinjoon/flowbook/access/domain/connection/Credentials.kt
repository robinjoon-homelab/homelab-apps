package xyz.robinjoon.flowbook.access.domain.connection

import xyz.robinjoon.flowbook.access.domain.TokenHash
import java.time.Instant

/** 지금 쓸 수 있는 토큰 한 쌍. 갱신하면 둘 다 바뀌므로 갱신 토큰은 한 번만 쓸 수 있다. */
data class Credentials(
    val accessHash: TokenHash,
    val accessExpiresAt: Instant,
    val refreshHash: TokenHash,
)

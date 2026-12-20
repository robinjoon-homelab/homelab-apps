package xyz.robinjoon.agentdocs.access.domain.authorization

import xyz.robinjoon.agentdocs.access.domain.TokenHash
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import java.time.Duration

data class Approval(
    val userId: UserId,
    val lifetime: Duration,
    val codeHash: TokenHash,
)

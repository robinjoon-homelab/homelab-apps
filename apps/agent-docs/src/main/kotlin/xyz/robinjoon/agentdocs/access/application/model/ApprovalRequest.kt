package xyz.robinjoon.agentdocs.access.application.model

import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import java.util.UUID

data class ApprovalRequest(
    val accountId: UUID?,
    val grant: AccountGrant,
    val lifetimeDays: Int,
)

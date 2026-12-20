package xyz.robinjoon.agentdocs.access.application.model

import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import java.util.UUID

data class ScriptTokenRequest(
    val name: String,
    val grant: AccountGrant,
    val lifetimeDays: Int,
)

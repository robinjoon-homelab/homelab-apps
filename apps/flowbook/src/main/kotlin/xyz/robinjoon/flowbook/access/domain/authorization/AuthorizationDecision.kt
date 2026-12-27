package xyz.robinjoon.flowbook.access.domain.authorization

sealed interface AuthorizationDecision {
    data object Pending : AuthorizationDecision

    data class Approved(
        val approval: Approval,
    ) : AuthorizationDecision

    data object Denied : AuthorizationDecision

    data object Exchanged : AuthorizationDecision
}

package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.flowbook.access.application.port.output.AuthorizationRequestRepository
import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.authorization.Approval
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationAsk
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationDecision
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequest
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequestId
import xyz.robinjoon.flowbook.access.domain.authorization.PkceChallenge
import java.time.Instant

class ExposedAuthorizationRequestRepository : AuthorizationRequestRepository {
    override fun add(request: AuthorizationRequest) {
        AuthorizationRequestsTable.insert {
            it[id] = request.id.value
            it[clientId] = request.ask.clientId
            it[redirectUri] = request.ask.redirectUri
            it[state] = request.ask.state
            it[codeChallenge] = request.ask.challenge.value
            it[requestedPermission] = request.ask.requested
            write(it, request)
        }
    }

    override fun update(request: AuthorizationRequest) {
        AuthorizationRequestsTable.update({ AuthorizationRequestsTable.id eq request.id.value }) { write(it, request) }
    }

    override fun find(id: AuthorizationRequestId): AuthorizationRequest? = byId(id).singleOrNull()?.toRequest()

    override fun findForUpdate(id: AuthorizationRequestId): AuthorizationRequest? = byId(id).forUpdate().singleOrNull()?.toRequest()

    override fun findByCodeForUpdate(hash: TokenHash): AuthorizationRequest? =
        AuthorizationRequestsTable
            .selectAll()
            .where { AuthorizationRequestsTable.codeHash eq hash.value }
            .forUpdate()
            .singleOrNull()
            ?.toRequest()

    override fun deleteExpired(
        at: Instant,
        limit: Int,
    ) {
        val expired =
            AuthorizationRequestsTable
                .select(AuthorizationRequestsTable.id)
                .where { AuthorizationRequestsTable.expiresAt lessEq at.utc() }
                .limit(limit)
                .forUpdate(skipLocked)
                .map { it[AuthorizationRequestsTable.id] }
        AuthorizationRequestsTable.deleteWhere { id inList expired }
    }

    private fun byId(id: AuthorizationRequestId) =
        AuthorizationRequestsTable.selectAll().where { AuthorizationRequestsTable.id eq id.value }

    private fun write(
        statement: UpdateBuilder<*>,
        request: AuthorizationRequest,
    ) {
        val decision = request.decision
        statement[AuthorizationRequestsTable.decision] =
            when (decision) {
                AuthorizationDecision.Pending -> PENDING
                is AuthorizationDecision.Approved -> APPROVED
                AuthorizationDecision.Denied -> DENIED
                AuthorizationDecision.Exchanged -> EXCHANGED
            }
        statement[AuthorizationRequestsTable.expiresAt] = request.expiresAt.utc()
        if (decision is AuthorizationDecision.Approved) {
            statement[AuthorizationRequestsTable.approver] = decision.approval.login
            statement[AuthorizationRequestsTable.permission] = decision.approval.grant.permission
            statement[AuthorizationRequestsTable.spaces] =
                decision.approval.grant.spaces
                    ?.toList()
            statement[AuthorizationRequestsTable.codeHash] = decision.approval.codeHash.value
        }
    }

    private fun ResultRow.toRequest(): AuthorizationRequest =
        AuthorizationRequest.restore(
            AuthorizationRequestId(this[AuthorizationRequestsTable.id]),
            AuthorizationAsk(
                this[AuthorizationRequestsTable.clientId],
                this[AuthorizationRequestsTable.redirectUri],
                this[AuthorizationRequestsTable.state],
                PkceChallenge(this[AuthorizationRequestsTable.codeChallenge]),
                this[AuthorizationRequestsTable.requestedPermission],
            ),
            decisionOf(this),
            this[AuthorizationRequestsTable.expiresAt].toInstant(),
        )

    private fun decisionOf(row: ResultRow): AuthorizationDecision =
        when (val decision = row[AuthorizationRequestsTable.decision]) {
            PENDING -> AuthorizationDecision.Pending
            APPROVED -> AuthorizationDecision.Approved(approvalOf(row))
            DENIED -> AuthorizationDecision.Denied
            EXCHANGED -> AuthorizationDecision.Exchanged
            else -> error("Unknown authorization decision: $decision")
        }

    private fun approvalOf(row: ResultRow): Approval =
        Approval(
            requireNotNull(row[AuthorizationRequestsTable.approver]),
            grantOf(requireNotNull(row[AuthorizationRequestsTable.permission]), row[AuthorizationRequestsTable.spaces]),
            TokenHash(requireNotNull(row[AuthorizationRequestsTable.codeHash])),
        )

    private companion object {
        const val PENDING = "PENDING"
        const val APPROVED = "APPROVED"
        const val DENIED = "DENIED"
        const val EXCHANGED = "EXCHANGED"
    }
}

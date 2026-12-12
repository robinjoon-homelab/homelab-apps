package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.domain.TokenHash
import xyz.robinjoon.agentdocs.access.domain.authorization.Approval
import xyz.robinjoon.agentdocs.access.domain.authorization.AuthorizationAsk
import xyz.robinjoon.agentdocs.access.domain.authorization.AuthorizationRequest
import xyz.robinjoon.agentdocs.access.domain.authorization.AuthorizationRequestId
import xyz.robinjoon.agentdocs.access.domain.authorization.CodeExchange
import xyz.robinjoon.agentdocs.access.domain.authorization.PkceChallenge
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope
import xyz.robinjoon.agentdocs.access.domain.connection.Grant
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import java.time.Duration
import java.time.Instant
import java.util.UUID

class ExposedAuthorizationRequestRepositoryTest {
    private val database = MigratedH2Database()
    private val requests = ExposedAuthorizationRequestRepository()
    private val at = Instant.parse("2026-10-18T09:00:00.123456Z")
    private val userId = UserId(UUID.randomUUID())

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `an approved request is found by its code and stays findable after the exchange`() {
        val ask =
            AuthorizationAsk(
                "client",
                "http://localhost/callback",
                null,
                PkceChallenge("MpKhuRql5U_ItQvQquj4AyZQ-hTxEsV8TScgj9SGVsY"),
                "https://docs.example.com/mcp",
                ConnectionScope.READ,
            )
        val request = AuthorizationRequest.start(AuthorizationRequestId(UUID.randomUUID()), ask, at)
        val approval =
            Approval(userId, Grant.of(setOf(UUID.randomUUID()), ConnectionScope.EDIT), Duration.ofDays(30), TokenHash.of("code"))
        database.inTransaction { requests.add(request) }

        val approved = database.inTransaction { requests.update(request.approve(approval, at.plusSeconds(10))) }

        assertThat(approved).isEqualTo(request.approve(approval, at.plusSeconds(10)))
        assertThat(database.inTransaction { requests.findByCodeForUpdate(approval.codeHash) }).isEqualTo(approved)
        val exchange = CodeExchange(ask.clientId, approval.codeHash, ask.redirectUri, "dBjftJeZ4CVP-mB92K1uhbHmnd17tLmcpf1Or0dfHq4")
        val exchanged = approved.exchange(exchange, at.plusSeconds(60)).first
        database.inTransaction { requests.update(exchanged) }
        assertThat(database.inTransaction { requests.findByCodeForUpdate(approval.codeHash) }).isEqualTo(exchanged)
    }
}

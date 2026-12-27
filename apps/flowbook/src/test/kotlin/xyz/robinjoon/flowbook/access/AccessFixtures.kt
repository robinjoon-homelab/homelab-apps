package xyz.robinjoon.flowbook.access

import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.domain.Grant
import xyz.robinjoon.flowbook.access.domain.Permission
import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.authorization.Approval
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationAsk
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequest
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequestId
import xyz.robinjoon.flowbook.access.domain.authorization.PkceChallenge
import xyz.robinjoon.flowbook.access.domain.client.ClientMetadata
import xyz.robinjoon.flowbook.access.domain.client.OAuthClient
import xyz.robinjoon.flowbook.access.domain.connection.ClientRef
import xyz.robinjoon.flowbook.access.domain.connection.Connection
import xyz.robinjoon.flowbook.access.domain.connection.ConnectionId
import xyz.robinjoon.flowbook.access.domain.connection.Credentials
import xyz.robinjoon.flowbook.access.domain.connection.Delegation
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

object AccessFixtures {
    const val OWNER = "robinjoon"
    const val CLAUDE_CODE = "https://claude.ai/oauth/claude-code-client-metadata"
    const val CALLBACK = "http://localhost:50111/callback"

    // RFC 7636 부록 B의 예시다.
    const val VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
    const val CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"

    val now: Instant = Instant.parse("2026-12-27T09:00:00Z")
    val clock: Clock = Clock.fixed(now, ZoneOffset.UTC)
    val space: UUID = UUID.fromString("33333333-3333-4333-8333-333333333333")
    val settings = AccessSettings(OWNER, "https://flow.example.com")
    val client = OAuthClient.register(CLAUDE_CODE, ClientMetadata.of("Claude Code", listOf("http://localhost/callback")), now)

    fun request(requested: Permission? = Permission.EDIT): AuthorizationRequest =
        AuthorizationRequest.start(
            AuthorizationRequestId(UUID.fromString("55555555-5555-4555-8555-555555555555")),
            AuthorizationAsk(CLAUDE_CODE, CALLBACK, "state", PkceChallenge(CHALLENGE), requested),
            now,
        )

    fun approval(code: String): Approval = Approval(OWNER, Grant.within(Permission.COMMENT, setOf(space)), TokenHash.of(code))

    fun connection(
        name: String = "one",
        at: Instant = now,
    ): Connection =
        Connection.issue(
            ConnectionId(UUID.nameUUIDFromBytes(name.toByteArray())),
            Delegation(OWNER, ClientRef(CLAUDE_CODE, "Claude Code", "claude.ai"), Grant.within(Permission.COMMENT, setOf(space))),
            credentials(name, at),
            at,
        )

    fun credentials(
        name: String,
        at: Instant,
    ): Credentials = Credentials(TokenHash.of("access-$name"), at.plus(Duration.ofHours(1)), TokenHash.of("refresh-$name"))
}

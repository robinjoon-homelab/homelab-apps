package xyz.robinjoon.flowbook.access.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.application.model.CodeGrant
import xyz.robinjoon.flowbook.access.application.model.OAuthException
import xyz.robinjoon.flowbook.access.application.model.RefreshGrant
import xyz.robinjoon.flowbook.access.application.model.TokenSet
import xyz.robinjoon.flowbook.access.application.port.input.TokenUseCase
import xyz.robinjoon.flowbook.access.application.port.output.AuthorizationRequestRepository
import xyz.robinjoon.flowbook.access.application.port.output.ConnectionRepository
import xyz.robinjoon.flowbook.access.application.port.output.SecretSource
import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.authorization.Approval
import xyz.robinjoon.flowbook.access.domain.authorization.CodeExchange
import xyz.robinjoon.flowbook.access.domain.authorization.CodeRefusedException
import xyz.robinjoon.flowbook.access.domain.connection.ClientRef
import xyz.robinjoon.flowbook.access.domain.connection.Connection
import xyz.robinjoon.flowbook.access.domain.connection.ConnectionId
import xyz.robinjoon.flowbook.access.domain.connection.Credentials
import xyz.robinjoon.flowbook.access.domain.connection.Delegation
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Transactional
class TokenService(
    private val requests: AuthorizationRequestRepository,
    private val connections: ConnectionRepository,
    private val directory: ClientDirectory,
    private val secrets: SecretSource,
    private val settings: AccessSettings,
    private val clock: Clock,
) : TokenUseCase {
    override fun exchange(grant: CodeGrant): TokenSet {
        val exchange =
            CodeExchange(
                required(grant.clientId, "client_id"),
                TokenHash.of(required(grant.code, "code")),
                required(grant.redirectUri, "redirect_uri"),
                required(grant.verifier, "code_verifier"),
            )
        requireResource(grant.resources)
        val now = clock.instant()
        val approval = redeem(exchange, now)
        requireOwner(approval.login)
        val client = directory.find(exchange.clientId) ?: throw OAuthException("invalid_client", "unknown client_id")
        val delegation = Delegation(approval.login, ClientRef(client.clientId, client.metadata.name, client.host), approval.grant)
        return issue(now) { credentials ->
            Connection.issue(ConnectionId(UUID.randomUUID()), delegation, credentials, now).also(connections::add)
        }
    }

    override fun refresh(grant: RefreshGrant): TokenSet {
        val token = required(grant.refreshToken, "refresh_token")
        requireResource(grant.resources)
        val now = clock.instant()
        val connection =
            connections.findByRefreshForUpdate(TokenHash.of(token))?.takeIf { it.isActiveAt(now) }
                ?: throw OAuthException("invalid_grant", "the refresh token is unknown, already used, or its connection ended")
        requireOwner(connection.delegation.login)
        if (grant.clientId != null && grant.clientId != connection.delegation.client.clientId) {
            throw OAuthException("invalid_grant", "the refresh token was issued to another client")
        }
        return issue(now) { credentials -> connection.rotate(credentials, now).also(connections::update) }
    }

    override fun revoke(token: String?) {
        val connection = connections.findByTokenForUpdate(TokenHash.of(required(token, "token"))) ?: return
        connections.update(connection.revoke(clock.instant()))
    }

    private fun redeem(
        exchange: CodeExchange,
        now: Instant,
    ): Approval {
        val request = requests.findByCodeForUpdate(exchange.codeHash) ?: throw OAuthException("invalid_grant", "the code is unknown")
        val (exchanged, approval) =
            try {
                request.exchange(exchange, now)
            } catch (exception: CodeRefusedException) {
                throw OAuthException("invalid_grant", exception.message.orEmpty(), exception)
            }
        requests.update(exchanged)
        return approval
    }

    private fun issue(
        now: Instant,
        save: (Credentials) -> Connection,
    ): TokenSet {
        val (access, accessHash) = Tokens.next(secrets, Tokens.ACCESS)
        val (refresh, refreshHash) = Tokens.next(secrets, Tokens.REFRESH)
        val saved = save(Credentials(accessHash, now.plus(accessLifetime), refreshHash))
        val expiresIn = Duration.between(now, saved.credentials.accessExpiresAt).seconds
        return TokenSet(access, refresh, expiresIn, saved.delegation.grant.permission.wire)
    }

    private fun requireOwner(login: String) {
        if (!settings.isOwner(
                login,
            )
        ) {
            throw OAuthException("invalid_grant", "the account that approved this connection is no longer the owner")
        }
    }

    private fun requireResource(resources: List<String>) {
        if (!settings.accepts(resources)) throw OAuthException("invalid_target", "resource must be ${settings.resource}")
    }

    private fun required(
        value: String?,
        name: String,
    ): String = value?.takeIf(String::isNotBlank) ?: throw OAuthException("invalid_request", "$name is required")

    private companion object {
        val accessLifetime: Duration = Duration.ofHours(1)
    }
}

package xyz.robinjoon.flowbook.access.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.application.model.AuthorizationStart
import xyz.robinjoon.flowbook.access.application.model.AuthorizationView
import xyz.robinjoon.flowbook.access.application.model.AuthorizeRequest
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataUnavailableException
import xyz.robinjoon.flowbook.access.application.model.OAuthException
import xyz.robinjoon.flowbook.access.application.port.input.AuthorizationRequestNotFoundException
import xyz.robinjoon.flowbook.access.application.port.input.AuthorizationUseCase
import xyz.robinjoon.flowbook.access.application.port.output.AuthorizationRequestRepository
import xyz.robinjoon.flowbook.access.application.port.output.SecretSource
import xyz.robinjoon.flowbook.access.domain.Grant
import xyz.robinjoon.flowbook.access.domain.InvalidAccessException
import xyz.robinjoon.flowbook.access.domain.Permission
import xyz.robinjoon.flowbook.access.domain.authorization.Approval
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationAsk
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequest
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequestId
import xyz.robinjoon.flowbook.access.domain.authorization.PkceChallenge
import xyz.robinjoon.flowbook.application.port.output.SpaceCatalog
import java.time.Clock
import java.util.UUID

@Transactional
class AuthorizationService(
    private val requests: AuthorizationRequestRepository,
    private val directory: ClientDirectory,
    private val spaces: SpaceCatalog,
    private val secrets: SecretSource,
    private val settings: AccessSettings,
    private val clock: Clock,
) : AuthorizationUseCase {
    override fun begin(request: AuthorizeRequest): AuthorizationStart =
        try {
            start(request)
        } catch (exception: OAuthException) {
            AuthorizationStart.Rejected(exception.message.orEmpty())
        } catch (exception: ClientMetadataUnavailableException) {
            AuthorizationStart.Rejected(exception.message.orEmpty())
        }

    @Transactional(readOnly = true)
    override fun describe(id: AuthorizationRequestId): AuthorizationView {
        val request = waiting(requests.find(id))
        val client = directory.find(request.ask.clientId) ?: throw AuthorizationRequestNotFoundException()
        return AuthorizationView(request, client, spaces.list())
    }

    override fun approve(
        login: String,
        id: AuthorizationRequestId,
        grant: Grant,
    ): String {
        val request = waiting(requests.findForUpdate(id))
        val unknown = grant.spaces.orEmpty() - spaces.list().map { it.id }.toSet()
        if (unknown.isNotEmpty()) throw InvalidAccessException("unknown space: ${unknown.joinToString()}")
        val (code, hash) = Tokens.next(secrets, Tokens.CODE)
        requests.update(request.approve(Approval(login, grant, hash), clock.instant()))
        return redirect(request.ask.redirectUri, request.ask.state, "code" to code)
    }

    override fun deny(id: AuthorizationRequestId): String {
        val request = waiting(requests.findForUpdate(id))
        requests.update(request.deny(clock.instant()))
        return redirect(
            request.ask.redirectUri,
            request.ask.state,
            "error" to "access_denied",
            "error_description" to "the owner denied the connection",
        )
    }

    private fun start(request: AuthorizeRequest): AuthorizationStart {
        val clientId = request.clientId ?: return AuthorizationStart.Rejected("client_id is missing")
        // PostgreSQL은 NUL을 저장하지 못한다. 규격이 허용하는 글자는 보이는 ASCII뿐이라 제어 문자는 모두 거절한다.
        if (request.state?.any(Char::isISOControl) == true) return AuthorizationStart.Rejected("state must not contain control characters")
        val client = directory.resolve(clientId)
        val redirectUri =
            request.redirectUri?.takeIf(client::allowsRedirect)
                ?: return AuthorizationStart.Rejected("redirect_uri is not registered for this client")
        val challenge =
            try {
                challengeOf(request)
            } catch (exception: OAuthException) {
                if (!client.trustsRedirect(redirectUri)) return AuthorizationStart.Rejected(exception.message.orEmpty())
                val location =
                    redirect(redirectUri, request.state, "error" to exception.error, "error_description" to exception.message.orEmpty())
                return AuthorizationStart.RedirectWithError(location)
            }
        val ask = AuthorizationAsk(clientId, redirectUri, request.state, challenge, requestedPermission(request.target.scope))
        val now = clock.instant()
        requests.deleteExpired(now, CLEANUP_LIMIT)
        val started = AuthorizationRequest.start(AuthorizationRequestId(UUID.randomUUID()), ask, now)
        requests.add(started)
        return AuthorizationStart.Started(started.id)
    }

    /** 돌아갈 주소를 확인한 뒤에 찾은 잘못은, 그 주소를 믿을 수 있으면 클라이언트에게 돌려보낸다. */
    private fun challengeOf(request: AuthorizeRequest): PkceChallenge {
        val challenge = request.pkce.challenge
        if (request.responseType != "code") throw OAuthException("unsupported_response_type", "response_type must be code")
        if (challenge == null || request.pkce.method != "S256") {
            throw OAuthException("invalid_request", "PKCE with code_challenge_method S256 is required")
        }
        if (!settings.accepts(request.target.resources)) throw OAuthException("invalid_target", "resource must be ${settings.resource}")
        return try {
            PkceChallenge(challenge)
        } catch (exception: InvalidAccessException) {
            throw OAuthException("invalid_request", exception.message.orEmpty(), exception)
        }
    }

    private fun requestedPermission(scope: String?): Permission? = scope?.split(' ')?.mapNotNull(Permission::of)?.maxOrNull()

    private fun waiting(request: AuthorizationRequest?): AuthorizationRequest =
        request?.takeIf { it.isOpenAt(clock.instant()) } ?: throw AuthorizationRequestNotFoundException()

    // iss가 있어야 클라이언트가 어느 서버의 응답인지 구별한다(RFC 9207).
    private fun redirect(
        redirectUri: String,
        state: String?,
        vararg result: Pair<String, String>,
    ): String = OAuthRedirects.build(redirectUri, listOf(*result, "state" to state, "iss" to settings.issuer))

    private companion object {
        // 요청 하나가 한 행을 만들고 여러 행을 지우므로 주기 작업 없이도 줄어든다. 한 번에 오래 걸리지 않도록 개수를 막는다.
        const val CLEANUP_LIMIT = 100
    }
}

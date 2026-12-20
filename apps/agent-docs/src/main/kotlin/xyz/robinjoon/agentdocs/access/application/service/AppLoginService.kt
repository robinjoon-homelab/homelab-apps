package xyz.robinjoon.agentdocs.access.application.service

import xyz.robinjoon.agentdocs.access.application.model.AppExchange
import xyz.robinjoon.agentdocs.access.application.model.AppLogin
import xyz.robinjoon.agentdocs.access.application.model.AppLoginError
import xyz.robinjoon.agentdocs.access.application.model.AppLoginTicket
import xyz.robinjoon.agentdocs.access.application.port.input.AppLoginUseCase
import xyz.robinjoon.agentdocs.access.application.port.output.SecretSource
import xyz.robinjoon.agentdocs.access.domain.InvalidAccessException
import xyz.robinjoon.agentdocs.access.domain.TokenHash
import xyz.robinjoon.agentdocs.access.domain.authorization.PkceChallenge
import xyz.robinjoon.agentdocs.application.model.Caller
import java.time.Clock
import java.time.Instant
import java.util.UUID

// 단일 서버에서 각 단계가 앞 단계의 키를 소비한다. 재시작 시 미완료 로그인만 만료된다.
class AppLoginService(
    private val secrets: SecretSource,
    private val clock: Clock,
    private val issuer: String,
) : AppLoginUseCase {
    private val pending = mutableMapOf<TokenHash, Attempt>()
    private val github = mutableMapOf<TokenHash, Attempt>()
    private val grants = mutableMapOf<TokenHash, Grant>()
    private var minute = Long.MIN_VALUE
    private var starts = 0

    @Synchronized
    override fun start(login: AppLogin): AppLoginTicket? {
        val now = clock.instant()
        if (!available(now)) return null
        if (login.issuer != issuer || login.method != "S256" || !tokenPattern.matches(login.state) || !validRedirect(login.redirectUri)) {
            throw InvalidAccessException("invalid app login")
        }
        val challenge = PkceChallenge(login.challenge)
        val id = secrets.next()
        pending[TokenHash.of(id)] = Attempt(login.redirectUri, login.state, challenge, now.plusSeconds(LOGIN_SECONDS))
        return AppLoginTicket(issuer, id)
    }

    private fun validRedirect(uri: String): Boolean {
        if (uri == ANDROID) return true
        val port =
            loopback
                .matchEntire(uri)
                ?.groupValues
                ?.get(1)
                ?.toIntOrNull() ?: return false
        return port in 1..MAX_PORT
    }

    private fun available(now: Instant): Boolean {
        val current = now.epochSecond / MINUTE
        if (minute != current) {
            starts = 0
            minute = current
        }
        if (starts >= STARTS_PER_MINUTE) return false
        starts += 1
        pending.entries.removeIf { it.value.expires <= now }
        github.entries.removeIf { it.value.expires <= now }
        grants.entries.removeIf { it.value.expires <= now }
        return true
    }

    @Synchronized
    override fun bind(
        requestId: String,
        state: String,
        githubState: String,
    ): Boolean {
        val key = TokenHash.of(requestId)
        val attempt = pending[key] ?: return false
        if (attempt.state != state || attempt.expires <= clock.instant() || githubState.isBlank()) return false
        if (github.putIfAbsent(TokenHash.of(githubState), attempt) != null) return false
        pending.remove(key)
        return true
    }

    @Synchronized
    override fun authenticated(
        githubState: String,
        caller: Caller,
    ): String? {
        val attempt = take(githubState) ?: return null
        if (caller.agent != null) return null
        val code = secrets.next()
        grants[TokenHash.of(code)] = Grant(attempt, caller.userId, clock.instant().plusSeconds(CODE_SECONDS))
        return "${attempt.uri}?code=$code&state=${attempt.state}"
    }

    @Synchronized
    override fun failed(
        githubState: String,
        error: AppLoginError,
    ): String? {
        val attempt = take(githubState) ?: return null
        return "${attempt.uri}?error=${error.code}&state=${attempt.state}"
    }

    private fun take(githubState: String): Attempt? = github.remove(TokenHash.of(githubState))?.takeIf { clock.instant() < it.expires }

    @Synchronized
    override fun exchange(request: AppExchange): UUID? {
        if (request.issuer != issuer || !tokenPattern.matches(request.code)) return null
        val key = TokenHash.of(request.code)
        val grant = grants[key] ?: return null
        val attempt = grant.attempt
        if (attempt.uri != request.redirectUri || attempt.state != request.state) return null
        if (clock.instant() >= grant.expires || !attempt.challenge.matches(request.verifier)) return null
        grants.remove(key)
        return grant.user
    }

    private class Attempt(
        val uri: String,
        val state: String,
        val challenge: PkceChallenge,
        val expires: Instant,
    )

    private class Grant(
        val attempt: Attempt,
        val user: UUID,
        val expires: Instant,
    )

    private companion object {
        const val ANDROID = "xyz.robinjoon.agentdocs.client://oauth/callback"
        val loopback = Regex("""http://127\.0\.0\.1:([1-9][0-9]{0,4})/oauth/callback""")
        val tokenPattern = Regex("[A-Za-z0-9_-]{43}")
        const val MAX_PORT = 65535
        const val LOGIN_SECONDS = 600L
        const val CODE_SECONDS = 60L
        const val MINUTE = 60L
        const val STARTS_PER_MINUTE = 30
    }
}

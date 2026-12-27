package xyz.robinjoon.flowbook.access.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.application.model.SignedIn
import xyz.robinjoon.flowbook.access.application.port.input.SignInRefusedException
import xyz.robinjoon.flowbook.access.application.port.input.WebSessionUseCase
import xyz.robinjoon.flowbook.access.application.port.output.SecretSource
import xyz.robinjoon.flowbook.access.application.port.output.WebSessionRepository
import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.session.WebSession
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerKind
import xyz.robinjoon.flowbook.application.model.CallerPermission
import java.time.Clock

@Transactional
class WebSessionService(
    private val sessions: WebSessionRepository,
    private val secrets: SecretSource,
    private val settings: AccessSettings,
    private val clock: Clock,
) : WebSessionUseCase {
    override fun start(login: String): String {
        if (!settings.isOwner(login)) throw SignInRefusedException()
        val now = clock.instant()
        sessions.deleteUnusedSince(now.minus(WebSession.idleLimit))
        val (token, hash) = Tokens.next(secrets, Tokens.SESSION)
        sessions.add(WebSession.start(hash, login, now))
        return token
    }

    /** 소유자 설정을 바꾸면 이전 소유자의 로그인은 다음 요청부터 통하지 않는다. */
    override fun signedIn(token: String): SignedIn? {
        val now = clock.instant()
        val session = sessions.find(TokenHash.of(token))?.takeIf { it.acceptsAt(now) && settings.isOwner(it.login) } ?: return null
        val renewed = session.renewedAt(now)
        renewed?.let(sessions::update)
        return SignedIn(Caller(CallerKind.HUMAN, session.login, CallerPermission.EDIT), renewed != null)
    }

    override fun end(token: String) = sessions.delete(TokenHash.of(token))
}

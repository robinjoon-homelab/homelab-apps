package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.core.user.OAuth2User
import org.springframework.security.web.authentication.AuthenticationSuccessHandler
import xyz.robinjoon.flowbook.access.application.port.input.SignInRefusedException
import xyz.robinjoon.flowbook.access.application.port.input.WebSessionUseCase

/** GitHub이나 SMS는 누구인지만 알려 준다. 들어올 수 있는지는 로그인을 시작할 때 정한다. */
class SignInSuccessHandler(
    private val sessions: WebSessionUseCase,
    private val cookie: SessionCookie,
) : AuthenticationSuccessHandler {
    override fun onAuthenticationSuccess(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authentication: Authentication,
    ) {
        val account = (authentication.principal as? OAuth2User)?.attributes.orEmpty()
        val login = (account["login"] ?: account["preferred_username"]) as? String
        val token =
            try {
                sessions.start(login.orEmpty())
            } catch (exception: SignInRefusedException) {
                log.warn("GitHub sign-in refused: {}", exception.message)
                response.sendRedirect("/login?error=not_allowed")
                return
            }
        cookie.write(response, token)
        response.sendRedirect(ReturnPath.take(request) ?: "/")
    }

    private companion object {
        val log = LoggerFactory.getLogger(SignInSuccessHandler::class.java)
    }
}

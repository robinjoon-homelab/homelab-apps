package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.security.core.AuthenticationException
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.OAuth2ErrorCodes
import org.springframework.security.web.authentication.AuthenticationFailureHandler

/** GitHub이나 SMS가 준 오류 코드와 메시지, 원인 예외에는 코드나 토큰이 들어 있을 수 있어서 예외의 종류만 남긴다. */
class SignInFailureHandler(
    // SMS는 차단한 사람을 이 코드로 거절한다. GitHub에서 같은 코드는 본인이 취소했다는 뜻이다.
    private val deniedMeansNotAllowed: Boolean,
) : AuthenticationFailureHandler {
    override fun onAuthenticationFailure(
        request: HttpServletRequest,
        response: HttpServletResponse,
        exception: AuthenticationException,
    ) {
        log.warn("GitHub sign-in failed: {}", exception.javaClass.simpleName)
        val code = (exception as? OAuth2AuthenticationException)?.error?.errorCode
        response.sendRedirect(
            if (deniedMeansNotAllowed &&
                code == OAuth2ErrorCodes.ACCESS_DENIED
            ) {
                "/login?error=not_allowed"
            } else {
                "/login?error=failed"
            },
        )
    }

    private companion object {
        val log = LoggerFactory.getLogger(SignInFailureHandler::class.java)
    }
}

package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.authentication.AuthenticationFailureHandler

/** GitHub이 준 오류 코드와 메시지, 원인 예외에는 코드나 토큰이 들어 있을 수 있어서 예외의 종류만 남긴다. */
class SignInFailureHandler : AuthenticationFailureHandler {
    override fun onAuthenticationFailure(
        request: HttpServletRequest,
        response: HttpServletResponse,
        exception: AuthenticationException,
    ) {
        log.warn("GitHub sign-in failed: {}", exception.javaClass.simpleName)
        response.sendRedirect("/login?error=failed")
    }

    private companion object {
        val log = LoggerFactory.getLogger(SignInFailureHandler::class.java)
    }
}

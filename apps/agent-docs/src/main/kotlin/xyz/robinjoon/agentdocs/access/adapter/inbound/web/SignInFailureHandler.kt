package xyz.robinjoon.agentdocs.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.security.core.AuthenticationException
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.web.authentication.AuthenticationFailureHandler

// Provider error codes, messages and nested causes can all contain credentials.
class SignInFailureHandler : AuthenticationFailureHandler {
    override fun onAuthenticationFailure(
        request: HttpServletRequest,
        response: HttpServletResponse,
        exception: AuthenticationException,
    ) {
        val reason =
            when {
                exception !is OAuth2AuthenticationException -> "credentials"
                exception.error.errorCode == GitHubUserService.NOT_ALLOWED -> GitHubUserService.NOT_ALLOWED
                else -> "oauth"
            }
        log.warn("GitHub sign-in failed: reason={}", reason)
        response.sendRedirect(if (reason == GitHubUserService.NOT_ALLOWED) "/login?error=not_allowed" else "/login?error=failed")
    }

    private companion object {
        val log = LoggerFactory.getLogger(SignInFailureHandler::class.java)
    }
}

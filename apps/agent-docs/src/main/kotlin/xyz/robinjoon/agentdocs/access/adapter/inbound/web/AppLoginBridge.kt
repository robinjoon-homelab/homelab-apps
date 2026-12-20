package xyz.robinjoon.agentdocs.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.Authentication
import org.springframework.security.core.AuthenticationException
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest
import org.springframework.security.web.authentication.AuthenticationFailureHandler
import org.springframework.security.web.authentication.AuthenticationSuccessHandler
import xyz.robinjoon.agentdocs.access.application.model.AppLoginError
import xyz.robinjoon.agentdocs.access.application.port.input.AppLoginUseCase

// Spring이 브라우저 세션의 GitHub state를 확인하고 소비한 경우만 앱으로 돌려보낸다.
class AppLoginBridge(
    private val apps: AppLoginUseCase,
    private val web: SignInSuccessHandler,
) : AuthorizationRequestRepository<OAuth2AuthorizationRequest>,
    AuthenticationSuccessHandler,
    AuthenticationFailureHandler {
    private val repository = HttpSessionOAuth2AuthorizationRequestRepository()
    private val failure = SignInFailureHandler()

    override fun loadAuthorizationRequest(request: HttpServletRequest) = repository.loadAuthorizationRequest(request)

    fun prepare(
        request: HttpServletRequest,
        authorization: OAuth2AuthorizationRequest,
    ): OAuth2AuthorizationRequest? {
        if (request.method != "GET" || request.getHeader("Authorization") != null || request.getParameter("next") != null) return null
        val id = request.getParameterValues("app")?.singleOrNull() ?: return null
        val state = request.getParameterValues("state")?.singleOrNull() ?: return null
        val githubState = authorization.state ?: return null
        if (!apps.bind(id, state, githubState)) return null
        return OAuth2AuthorizationRequest.from(authorization).attributes { it[APP] = true }.build()
    }

    override fun saveAuthorizationRequest(
        authorizationRequest: OAuth2AuthorizationRequest,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ) {
        if (authorizationRequest.getAttribute<Boolean>(APP) == true) response.setHeader("Referrer-Policy", "no-referrer")
        repository.saveAuthorizationRequest(authorizationRequest, request, response)
    }

    override fun removeAuthorizationRequest(
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): OAuth2AuthorizationRequest? {
        val saved = repository.removeAuthorizationRequest(request, response) ?: return null
        if (saved.getAttribute<Boolean>(APP) == true) {
            if (request.getParameterValues("state")?.size != 1 || request.getHeader("Authorization") != null) return null
            request.setAttribute(APP, saved.state)
        }
        return saved
    }

    override fun onAuthenticationSuccess(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authentication: Authentication,
    ) {
        val state = request.getAttribute(APP) as? String ?: return web.onAuthenticationSuccess(request, response, authentication)
        val person = authentication.principal as? CallerUser
        redirect(response, person?.let { apps.authenticated(state, it.caller) })
    }

    override fun onAuthenticationFailure(
        request: HttpServletRequest,
        response: HttpServletResponse,
        exception: AuthenticationException,
    ) {
        val state = request.getAttribute(APP) as? String ?: return failure.onAuthenticationFailure(request, response, exception)
        val error =
            when ((exception as? OAuth2AuthenticationException)?.error?.errorCode) {
                GitHubUserService.NOT_ALLOWED -> AppLoginError.NOT_ALLOWED
                "access_denied" -> AppLoginError.DENIED
                else -> AppLoginError.FAILED
            }
        redirect(response, apps.failed(state, error))
    }

    private fun redirect(
        response: HttpServletResponse,
        destination: String?,
    ) {
        response.setHeader("Cache-Control", "no-store")
        response.setHeader("Referrer-Policy", "no-referrer")
        response.sendRedirect(destination ?: "/login?error=failed")
    }

    private companion object {
        const val APP = "agent-docs.app-login"
    }
}

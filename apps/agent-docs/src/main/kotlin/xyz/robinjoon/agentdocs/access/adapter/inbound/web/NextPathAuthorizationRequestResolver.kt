package xyz.robinjoon.agentdocs.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest

// Remembers ?next= when sign-in starts, then lets Spring build the GitHub authorization request as usual.
class NextPathAuthorizationRequestResolver(
    registrations: ClientRegistrationRepository,
    private val apps: AppLoginBridge,
) : OAuth2AuthorizationRequestResolver {
    private val delegate = DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization")

    override fun resolve(request: HttpServletRequest): OAuth2AuthorizationRequest? = delegate.resolve(request)?.let { prepare(request, it) }

    override fun resolve(
        request: HttpServletRequest,
        clientRegistrationId: String,
    ): OAuth2AuthorizationRequest? = delegate.resolve(request, clientRegistrationId)?.let { prepare(request, it) }

    private fun prepare(
        request: HttpServletRequest,
        authorization: OAuth2AuthorizationRequest,
    ): OAuth2AuthorizationRequest? {
        if (request.getParameter("app") != null) return apps.prepare(request, authorization)
        NextPath.remember(request)
        return authorization
    }
}

package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest

/** Spring은 모르는 제공자 이름을 500으로 답한다. 쓰는 제공자가 아니면 로그인 주소로 보지 않고 넘겨서 404가 되게 한다. */
class SignInResolver(
    registrations: ClientRegistrationRepository,
    private val provider: String,
) : OAuth2AuthorizationRequestResolver {
    private val delegate = DefaultOAuth2AuthorizationRequestResolver(registrations, BASE)

    override fun resolve(request: HttpServletRequest): OAuth2AuthorizationRequest? =
        if (request.requestURI == "$BASE/$provider") delegate.resolve(request) else null

    override fun resolve(
        request: HttpServletRequest,
        clientRegistrationId: String,
    ): OAuth2AuthorizationRequest? = delegate.resolve(request, clientRegistrationId)

    private companion object {
        const val BASE = "/oauth2/authorization"
    }
}

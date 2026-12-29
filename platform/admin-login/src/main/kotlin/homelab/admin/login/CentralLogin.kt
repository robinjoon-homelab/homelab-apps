package homelab.admin.login

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.http.converter.FormHttpMessageConverter
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configurers.oauth2.client.OAuth2LoginConfigurer
import org.springframework.security.core.Authentication
import org.springframework.security.core.AuthenticationException
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest
import org.springframework.security.oauth2.client.registration.ClientRegistration
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.core.ClientAuthenticationMethod
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2ErrorCodes
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames
import org.springframework.security.oauth2.core.oidc.OidcScopes
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser
import org.springframework.security.oauth2.core.oidc.user.OidcUser
import org.springframework.security.web.DefaultRedirectStrategy
import org.springframework.security.web.authentication.AuthenticationFailureHandler
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration

private const val REGISTRATION_ID = "sms"
private val requestTimeout: Duration = Duration.ofSeconds(5)

/**
 * SMS 중앙 로그인의 클라이언트 쪽이다. 신원 확인만 맡고, 경로와 화면, 로그인 뒤 갈 곳은 앱의 보안 체인이 정한다.
 *
 * 주소를 모두 직접 적는다. issuer로 자동 조회하면 SMS가 멈춘 동안 앱도 시작하지 못한다.
 */
public class CentralLogin(
    private val properties: CentralLoginProperties,
    private val adminAuthority: String,
) {
    /** 로그인 시작 주소를 직접 해석하는 앱이 쓴다. */
    public val registrations: ClientRegistrationRepository = InMemoryClientRegistrationRepository(registration())

    public fun applyTo(login: OAuth2LoginConfigurer<HttpSecurity>) {
        login.clientRegistrationRepository(registrations)
        login.authorizedClientRepository(TokenDiscarder())
        login.tokenEndpoint { it.accessTokenResponseClient(tokenClient()) }
        login.userInfoEndpoint { it.oidcUserService(OAuth2UserService(::admin)) }
    }

    // 필요한 값은 서명을 확인한 ID 토큰에 모두 있다. SMS에 로그인한 사람이라도 이 앱의 관리자가 아니면 들이지 않는다.
    private fun admin(request: OidcUserRequest): OidcUser {
        val token = request.idToken
        if (token.getClaimAsString("github_id") != properties.adminGithubId) {
            throw OAuth2AuthenticationException(OAuth2Error(OAuth2ErrorCodes.ACCESS_DENIED))
        }
        return DefaultOidcUser(listOf(SimpleGrantedAuthority(adminAuthority)), token, IdTokenClaimNames.SUB)
    }

    // Spring의 기본 클라이언트는 끝없이 기다린다. SMS가 답하지 않으면 로그인만 실패하게 한다.
    private fun tokenClient(): RestClientAuthorizationCodeTokenResponseClient {
        val requests = JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(requestTimeout).build())
        requests.setReadTimeout(requestTimeout)
        val client =
            RestClient
                .builder()
                .requestFactory(requests)
                .configureMessageConverters {
                    it.addCustomConverter(FormHttpMessageConverter())
                    it.addCustomConverter(OAuth2AccessTokenResponseHttpMessageConverter())
                }.defaultStatusHandler(OAuth2ErrorResponseErrorHandler())
                .build()
        return RestClientAuthorizationCodeTokenResponseClient().apply { setRestClient(client) }
    }

    private fun registration(): ClientRegistration =
        ClientRegistration
            .withRegistrationId(REGISTRATION_ID)
            .clientId(properties.appId)
            // 공개 클라이언트다. 비밀 대신 PKCE와 SMS에 등록한 주소로 확인한다.
            .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .scope(OidcScopes.OPENID)
            .redirectUri(properties.redirectUri)
            .issuerUri(properties.issuer)
            .authorizationUri("${properties.issuer}/oauth2/authorize")
            .tokenUri("${properties.serverUrl}/oauth2/token")
            .jwkSetUri("${properties.serverUrl}/oauth2/jwks")
            .userNameAttributeName(IdTokenClaimNames.SUB)
            .build()

    private class TokenDiscarder : OAuth2AuthorizedClientRepository {
        override fun <T : OAuth2AuthorizedClient> loadAuthorizedClient(
            clientRegistrationId: String,
            principal: Authentication,
            request: HttpServletRequest,
        ): T? = null

        override fun saveAuthorizedClient(
            authorizedClient: OAuth2AuthorizedClient,
            principal: Authentication,
            request: HttpServletRequest,
            response: HttpServletResponse,
        ) = Unit

        override fun removeAuthorizedClient(
            clientRegistrationId: String,
            principal: Authentication,
            request: HttpServletRequest,
            response: HttpServletResponse,
        ) = Unit
    }

    public companion object {
        /** 앱이 정한 시작 경로 뒤에 붙는 이름이다. SMS에 등록한 돌아올 주소도 이 이름으로 끝난다. */
        public const val NAME: String = REGISTRATION_ID
    }
}

/** 권한이 없는 사람과 끝내지 못한 로그인을 로그인 화면의 서로 다른 안내로 보낸다. */
public class CentralLoginFailureHandler(
    private val loginPath: String,
) : AuthenticationFailureHandler {
    private val redirects = DefaultRedirectStrategy()

    public override fun onAuthenticationFailure(
        request: HttpServletRequest,
        response: HttpServletResponse,
        exception: AuthenticationException,
    ) {
        val code = (exception as? OAuth2AuthenticationException)?.error?.errorCode
        val state = if (code == OAuth2ErrorCodes.ACCESS_DENIED) "denied" else "failed"
        redirects.sendRedirect(request, response, "$loginPath?$state")
    }
}

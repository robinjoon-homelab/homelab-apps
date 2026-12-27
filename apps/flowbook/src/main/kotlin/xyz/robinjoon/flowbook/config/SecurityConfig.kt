package xyz.robinjoon.flowbook.config

import jakarta.servlet.DispatcherType
import org.springframework.boot.web.servlet.ServletContextInitializer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.intercept.AuthorizationFilter
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository
import org.springframework.security.web.csrf.CsrfFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.AnonymousBodyLimitFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.ApiAccessDeniedHandler
import xyz.robinjoon.flowbook.access.adapter.inbound.web.ApiAuthenticationEntryPoint
import xyz.robinjoon.flowbook.access.adapter.inbound.web.BearerTokenFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.GitHubSignInResolver
import xyz.robinjoon.flowbook.access.adapter.inbound.web.GitHubTokenDiscarder
import xyz.robinjoon.flowbook.access.adapter.inbound.web.ParameterFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SameOriginFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SessionCookie
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SessionCookieFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SessionCsrfTokens
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SignInFailureHandler
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SignInSuccessHandler
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SignOutHandler
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.application.port.input.AgentCallerUseCase
import xyz.robinjoon.flowbook.access.application.port.input.WebSessionUseCase

/**
 * 에이전트와 사람의 인증을 섞지 않는다. MCP는 연결 토큰만 받으므로 브라우저 쿠키를 노린 요청이 통하지 않고, 나머지는
 * 웹 로그인 쿠키만 받으므로 에이전트가 연결을 승인하거나 회수할 수 없다.
 *
 * 필터를 빈으로 등록하면 Spring Boot가 모든 요청에 한 번 더 끼워 넣으므로 여기서 직접 만든다.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
class SecurityConfig {
    @Bean
    @Order(1)
    fun agentSecurityFilterChain(
        http: HttpSecurity,
        callers: AgentCallerUseCase,
        settings: AccessSettings,
    ): SecurityFilterChain =
        http
            .securityMatcher("/mcp", "/mcp/**", "/oauth/token", "/oauth/revoke", "/oauth/register", "/.well-known/**")
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .addFilterBefore(ParameterFilter(), AuthorizationFilter::class.java)
            .addFilterBefore(BearerTokenFilter(callers), AuthorizationFilter::class.java)
            .addFilterAfter(AnonymousBodyLimitFilter(), BearerTokenFilter::class.java)
            .authorizeHttpRequests {
                it.dispatcherTypeMatchers(*internalDispatches).permitAll()
                it.requestMatchers("/mcp", "/mcp/**").authenticated()
                it.anyRequest().permitAll()
            }.exceptionHandling { it.authenticationEntryPoint(ApiAuthenticationEntryPoint(settings)) }
            .build()

    @Bean
    @Order(2)
    fun webSecurityFilterChain(
        http: HttpSecurity,
        sessions: WebSessionUseCase,
        settings: AccessSettings,
        registrations: ClientRegistrationRepository,
    ): SecurityFilterChain {
        val cookie = SessionCookie(settings.https)
        val denied = ApiAccessDeniedHandler()
        return http
            .csrf { it.csrfTokenRepository(SessionCsrfTokens(cookie)) }
            // CSRF 필터가 양식 본문을 읽으므로 그 전에 누구인지 확인하고 본문 크기를 막는다.
            .addFilterBefore(ParameterFilter(), CsrfFilter::class.java)
            .addFilterBefore(SameOriginFilter(settings.issuer, denied), CsrfFilter::class.java)
            .addFilterBefore(SessionCookieFilter(sessions, cookie), CsrfFilter::class.java)
            .addFilterBefore(AnonymousBodyLimitFilter(), CsrfFilter::class.java)
            // Spring이 요청을 다시 감싸면 요청의 principal이 CallerPrincipal이 아니게 된다.
            .servletApi { it.disable() }
            .requestCache { it.disable() }
            // 로그인은 쿠키와 데이터베이스에만 있다. HTTP 세션은 GitHub에 다녀오는 동안의 state만 가진다.
            .securityContext { it.securityContextRepository(RequestAttributeSecurityContextRepository()) }
            .authorizeHttpRequests {
                it.dispatcherTypeMatchers(*internalDispatches).permitAll()
                it.requestMatchers("/login", "/oauth2/authorization/*", "/actuator/health", "/actuator/health/**").permitAll()
                it.requestMatchers(HttpMethod.GET, "/oauth/authorize").permitAll()
                it.anyRequest().authenticated()
            }.exceptionHandling {
                it.authenticationEntryPoint(ApiAuthenticationEntryPoint(settings))
                it.accessDeniedHandler(denied)
            }.oauth2Login {
                it.loginPage("/login")
                it.authorizationEndpoint { endpoint -> endpoint.authorizationRequestResolver(GitHubSignInResolver(registrations)) }
                it.authorizedClientRepository(GitHubTokenDiscarder())
                it.successHandler(SignInSuccessHandler(sessions, cookie))
                it.failureHandler(SignInFailureHandler())
            }.logout { it.addLogoutHandler(SignOutHandler(sessions, cookie)).logoutSuccessUrl("/login") }
            .build()
    }

    /** GitHub에 다녀오는 동안의 state를 가리키는 쿠키도 다른 앱이 심지 못하게 한다. */
    @Bean
    fun loginStateCookie(settings: AccessSettings): ServletContextInitializer =
        ServletContextInitializer { context ->
            if (settings.https) {
                context.sessionCookieConfig.name = "__Host-JSESSIONID"
                context.sessionCookieConfig.path = "/"
                context.sessionCookieConfig.isSecure = true
            }
        }

    private companion object {
        // 처음 요청을 이미 검사했다. 다시 검사하면 오류 응답이 401로 바뀐다.
        val internalDispatches = arrayOf(DispatcherType.ASYNC, DispatcherType.ERROR)
    }
}

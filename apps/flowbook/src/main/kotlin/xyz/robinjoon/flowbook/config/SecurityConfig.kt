package xyz.robinjoon.flowbook.config

import jakarta.servlet.DispatcherType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.intercept.AuthorizationFilter
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository
import xyz.robinjoon.flowbook.access.adapter.inbound.web.ApiAccessDeniedHandler
import xyz.robinjoon.flowbook.access.adapter.inbound.web.ApiAuthenticationEntryPoint
import xyz.robinjoon.flowbook.access.adapter.inbound.web.BearerTokenFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.GitHubTokenDiscarder
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SessionCookie
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SessionCookieFilter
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
            .addFilterBefore(BearerTokenFilter(callers), AuthorizationFilter::class.java)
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
    ): SecurityFilterChain {
        val cookie = SessionCookie(secure = settings.issuer.startsWith("https://"))
        return http
            .csrf { it.spa() }
            .requestCache { it.disable() }
            // 로그인은 쿠키와 데이터베이스에만 있다. HTTP 세션은 GitHub에 다녀오는 동안의 state만 가진다.
            .securityContext { it.securityContextRepository(RequestAttributeSecurityContextRepository()) }
            .addFilterBefore(SessionCookieFilter(sessions, cookie), AuthorizationFilter::class.java)
            .authorizeHttpRequests {
                it.dispatcherTypeMatchers(*internalDispatches).permitAll()
                it.requestMatchers("/login", "/actuator/health", "/actuator/health/**").permitAll()
                it.requestMatchers(HttpMethod.GET, "/oauth/authorize").permitAll()
                it.anyRequest().authenticated()
            }.exceptionHandling {
                it.authenticationEntryPoint(ApiAuthenticationEntryPoint(settings))
                it.accessDeniedHandler(ApiAccessDeniedHandler())
            }.oauth2Login {
                it.loginPage("/login")
                it.authorizedClientRepository(GitHubTokenDiscarder())
                it.successHandler(SignInSuccessHandler(sessions, cookie))
                it.failureHandler(SignInFailureHandler())
            }.logout { it.addLogoutHandler(SignOutHandler(sessions, cookie)).logoutSuccessUrl("/login") }
            .build()
    }

    private companion object {
        // 처음 요청을 이미 검사했다. 다시 검사하면 오류 응답이 401로 바뀐다.
        val internalDispatches = arrayOf(DispatcherType.ASYNC, DispatcherType.ERROR)
    }
}

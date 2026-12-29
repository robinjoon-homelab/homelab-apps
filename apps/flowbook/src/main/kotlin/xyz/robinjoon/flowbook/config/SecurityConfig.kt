package xyz.robinjoon.flowbook.config

import homelab.admin.login.CentralLogin
import homelab.admin.login.CentralLoginProperties
import jakarta.servlet.DispatcherType
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.web.servlet.ServletContextInitializer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.annotation.web.configurers.oauth2.client.OAuth2LoginConfigurer
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.intercept.AuthorizationFilter
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository
import org.springframework.security.web.csrf.CsrfFilter
import org.springframework.security.web.header.writers.ContentSecurityPolicyHeaderWriter
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.util.matcher.NegatedRequestMatcher
import xyz.robinjoon.flowbook.access.adapter.inbound.web.ApiAccessDeniedHandler
import xyz.robinjoon.flowbook.access.adapter.inbound.web.ApiAuthenticationEntryPoint
import xyz.robinjoon.flowbook.access.adapter.inbound.web.BearerTokenFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.BodyLimitFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.GitHubTokenDiscarder
import xyz.robinjoon.flowbook.access.adapter.inbound.web.ParameterFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SameOriginFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SessionCookie
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SessionCookieFilter
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SessionCsrfTokens
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SignInFailureHandler
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SignInResolver
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SignInSuccessHandler
import xyz.robinjoon.flowbook.access.adapter.inbound.web.SignOutHandler
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.application.port.input.AgentCallerUseCase
import xyz.robinjoon.flowbook.access.application.port.input.WebSessionUseCase
import xyz.robinjoon.flowbook.design.adapter.inbound.web.UploadController

/**
 * 에이전트와 사람의 인증을 섞지 않는다. MCP는 연결 토큰만 받으므로 브라우저 쿠키를 노린 요청이 통하지 않고, 나머지는
 * 웹 로그인 쿠키만 받으므로 에이전트가 연결을 승인하거나 회수할 수 없다.
 *
 * 필터를 빈으로 등록하면 Spring Boot가 모든 요청에 한 번 더 끼워 넣으므로 여기서 직접 만든다.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties(CentralLoginProperties::class)
class SecurityConfig(
    private val centralLogin: CentralLoginProperties,
) {
    @Bean
    @Order(1)
    fun agentSecurityFilterChain(
        http: HttpSecurity,
        callers: AgentCallerUseCase,
        settings: AccessSettings,
    ): SecurityFilterChain =
        http
            .securityMatcher(
                "/mcp",
                "/mcp/**",
                "/oauth/token",
                "/oauth/revoke",
                "/oauth/register",
                "/.well-known/**",
                UploadController.PATH,
            ).csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .addFilterBefore(ParameterFilter(), AuthorizationFilter::class.java)
            .addFilterBefore(BearerTokenFilter(callers), AuthorizationFilter::class.java)
            .addFilterAfter(BodyLimitFilter(uploads), BearerTokenFilter::class.java)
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
            .addFilterBefore(BodyLimitFilter(), CsrfFilter::class.java)
            // Spring이 요청을 다시 감싸면 요청의 principal이 CallerPrincipal이 아니게 된다.
            .servletApi { it.disable() }
            .requestCache { it.disable() }
            .headers { it.addHeaderWriter(pagePolicy) }
            // 로그인은 쿠키와 데이터베이스에만 있다. HTTP 세션은 GitHub에 다녀오는 동안의 state만 가진다.
            .securityContext { it.securityContextRepository(RequestAttributeSecurityContextRepository()) }
            .authorizeHttpRequests {
                it.dispatcherTypeMatchers(*internalDispatches).permitAll()
                it.requestMatchers("/login", "/oauth2/authorization/*", "/actuator/health", "/actuator/health/**").permitAll()
                it.requestMatchers(HttpMethod.GET, "/oauth/authorize", METRICS, *screens).permitAll()
                it.anyRequest().authenticated()
            }.exceptionHandling {
                it.authenticationEntryPoint(ApiAuthenticationEntryPoint(settings))
                it.accessDeniedHandler(denied)
            }.oauth2Login {
                it.loginPage("/login")
                useProvider(it, registrations)
                it.successHandler(SignInSuccessHandler(sessions, cookie))
                it.failureHandler(SignInFailureHandler(deniedMeansNotAllowed = centralLogin.enabled))
            }.logout { it.addLogoutHandler(SignOutHandler(sessions, cookie)).logoutSuccessUrl("/login") }
            .build()
    }

    /** SMS 중앙 로그인을 켜면 GitHub에 직접 묻지 않는다. SMS가 확인한 GitHub 숫자 ID가 소유자와 같을 때만 통과한다. */
    private fun useProvider(
        login: OAuth2LoginConfigurer<HttpSecurity>,
        github: ClientRegistrationRepository,
    ) {
        if (centralLogin.enabled) {
            val sms = CentralLogin(centralLogin, OWNER_ROLE)
            sms.applyTo(login)
            login.authorizationEndpoint { it.authorizationRequestResolver(SignInResolver(sms.registrations, CentralLogin.NAME)) }
        } else {
            login.authorizationEndpoint { it.authorizationRequestResolver(SignInResolver(github, "github")) }
            login.authorizedClientRepository(GitHubTokenDiscarder())
        }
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
        /** Spring이 로그인 결과에 요구하는 값이다. 접근은 [SessionCookieFilter]가 확인한 로그인으로만 판단한다. */
        const val OWNER_ROLE = "ROLE_OWNER"

        // 이미지는 로그인 대신 일회용 비밀로 올린다. 비밀은 컨트롤러가 본문을 읽기 전에 확인한다.
        val uploads = PathPatternRequestMatcher.withDefaults().matcher(UploadController.PATH) to UploadController.MAX_BYTES

        /** 관리 포트에도 웹의 체인이 걸린다. 서비스 포트에는 이 주소가 없다. 두 포트의 주소는 [ManagementConfig]가 나눈다. */
        const val METRICS = "/actuator/prometheus"

        // 처음 요청을 이미 검사했다. 다시 검사하면 오류 응답이 401로 바뀐다.
        val internalDispatches = arrayOf(DispatcherType.ASYNC, DispatcherType.ERROR)

        /**
         * 누구나 받아도 되는 화면 파일과 화면 주소다. 데이터는 모두 /api에서 나가므로 로그인하지 않으면 빈 화면만 보인다.
         *
         * 화면 주소는 서버 안에서 /index.html로 넘기고, 넘긴 요청도 이 목록으로 통과한다. DispatcherType.FORWARD를 통째로 열면
         * 열린 주소가 실수로 /api로 넘겼을 때 데이터가 나간다.
         */
        val screens = arrayOf("/", "/index.html", "/icon.svg", "/assets/**", "/spaces/**", "/flows/**", "/connections")

        /**
         * 에이전트가 쓴 모양을 그리므로 웹의 거르기에 틈이 있어도 스크립트가 돌거나 밖으로 요청하지 못하게 한다. 그림은 /api와
         * 빌드한 파일에서만 오므로 data와 blob도 막는다. 자기 정책을 정한 응답에는 덧붙이지 않는다.
         *
         * API 문서는 빌드할 때 만든 인라인 스타일을 쓰고 외부 값을 담지 않아서 뺀다.
         */
        val pagePolicy =
            DelegatingRequestMatcherHeaderWriter(
                NegatedRequestMatcher(PathPatternRequestMatcher.withDefaults().matcher("/docs/**")),
                ContentSecurityPolicyHeaderWriter(
                    "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; font-src 'self'; connect-src 'self'; " +
                        "base-uri 'none'; form-action 'self'; frame-ancestors 'none'",
                ),
            )
    }
}

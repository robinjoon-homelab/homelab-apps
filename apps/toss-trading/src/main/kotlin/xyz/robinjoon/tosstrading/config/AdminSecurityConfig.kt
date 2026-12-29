package xyz.robinjoon.tosstrading.config

import homelab.admin.login.AdminSecurityProperties
import homelab.admin.login.CentralLogin
import homelab.admin.login.CentralLoginFailureHandler
import homelab.admin.login.CentralLoginProperties
import homelab.admin.login.GuardedAuthenticationProvider
import homelab.admin.login.LoginAttemptEvents
import homelab.admin.login.LoginAttemptGuard
import jakarta.servlet.DispatcherType
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.authentication.AuthenticationProvider
import org.springframework.security.authentication.LockedException
import org.springframework.security.config.Customizer.withDefaults
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.core.userdetails.User
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.crypto.factory.PasswordEncoderFactories
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.provisioning.InMemoryUserDetailsManager
import org.springframework.security.web.DefaultRedirectStrategy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.security.web.access.AccessDeniedHandlerImpl
import org.springframework.security.web.authentication.AuthenticationFailureHandler
import org.springframework.security.web.authentication.Http403ForbiddenEntryPoint
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint
import java.time.Clock
import java.time.Duration

private const val ADMIN_ROLE = "ROLE_ADMIN"
private const val ADMIN_LOGIN_PATH = "/login"

private const val CENTRAL_LOGIN_ENTRY = "/oauth2/authorization"
private const val CENTRAL_LOGIN_CALLBACK = "/login/oauth2/code/*"

private const val MAX_LOGIN_FAILURES = 5
private const val LOCK_MINUTES = 10L

private const val CONTENT_POLICY =
    "default-src 'self'; base-uri 'none'; frame-ancestors 'none'; object-src 'none'; form-action 'self'"

private val log = LoggerFactory.getLogger(AdminSecurityConfig::class.java)

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AdminSecurityProperties::class, CentralLoginProperties::class)
internal class AdminSecurityConfig(
    private val properties: AdminSecurityProperties,
    private val centralLogin: CentralLoginProperties,
) {
    private val open = centralLogin.enabled || properties.enabled

    @Bean
    fun adminPasswordEncoder(): PasswordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder()

    // 설정이 없어도 빈을 두어 Spring Boot가 임시 비밀번호의 기본 계정을 만들지 못하게 한다.
    @Bean
    fun adminUserDetailsService(encoder: PasswordEncoder): UserDetailsService {
        if (centralLogin.enabled) return InMemoryUserDetailsManager()
        if (!properties.enabled) {
            log.warn("Admin pages are closed: {}", properties.closedReason)
            return InMemoryUserDetailsManager()
        }
        val admin =
            User
                .withUsername(properties.username)
                .password(properties.storedPassword(encoder))
                .authorities(ADMIN_ROLE)
                .build()
        return InMemoryUserDetailsManager(admin)
    }

    @Bean
    fun loginAttemptGuard(clock: Clock): LoginAttemptGuard = LoginAttemptGuard(MAX_LOGIN_FAILURES, Duration.ofMinutes(LOCK_MINUTES), clock)

    @Bean
    fun loginAttemptEvents(guard: LoginAttemptGuard): LoginAttemptEvents = LoginAttemptEvents(guard)

    @Bean
    fun adminSecurityFilterChain(
        http: HttpSecurity,
        users: UserDetailsService,
        encoder: PasswordEncoder,
        guard: LoginAttemptGuard,
    ): SecurityFilterChain {
        // 로그인 성공 후에는 항상 홈으로 간다. 요청 파라미터를 세션에 남기지 않는다.
        http.requestCache { it.disable() }
        http.headers { headers ->
            headers.contentSecurityPolicy { it.policyDirectives(CONTENT_POLICY) }
            headers.referrerPolicy(withDefaults())
        }
        authorize(http)
        when {
            centralLogin.enabled -> configureCentralLogin(http)
            properties.enabled -> configureLogin(http, GuardedAuthenticationProvider(users, encoder, guard))
            else -> configureClosed(http)
        }
        return http.build()
    }

    private fun authorize(http: HttpSecurity) {
        http.authorizeHttpRequests { requests ->
            requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
            requests.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
            requests.requestMatchers(HttpMethod.GET, "/ui/tokens.css", "/ui/components.css", "/app/theme.css", "/app/app.css").permitAll()
            if (open) {
                requests.requestMatchers(HttpMethod.GET, ADMIN_LOGIN_PATH).permitAll()
                requests.anyRequest().hasAuthority(ADMIN_ROLE)
            } else {
                requests.anyRequest().denyAll()
            }
        }
    }

    private fun configureClosed(http: HttpSecurity) {
        http.logout { it.disable() }
        http.exceptionHandling { it.authenticationEntryPoint(Http403ForbiddenEntryPoint()) }
    }

    private fun configureLogin(
        http: HttpSecurity,
        provider: AuthenticationProvider,
    ) {
        http.authenticationProvider(provider)
        http.logout { it.logoutUrl("/logout").logoutSuccessUrl("$ADMIN_LOGIN_PATH?logout") }
        http.formLogin {
            it.loginPage(ADMIN_LOGIN_PATH)
            it.loginProcessingUrl(ADMIN_LOGIN_PATH)
            it.defaultSuccessUrl("/", true)
            it.failureHandler(redirectByFailure())
        }
        http.exceptionHandling { it.accessDeniedHandler(redirectStaleSessionToLogin()) }
    }

    // 로그인 화면을 거치지 않고 SMS로 바로 간다. SMS에 로그인돼 있으면 입력할 것이 없다. 로그인 화면은 로그아웃과 거절을 알릴 때만 쓴다.
    private fun configureCentralLogin(http: HttpSecurity) {
        http.logout { it.logoutUrl("/logout").logoutSuccessUrl("$ADMIN_LOGIN_PATH?logout") }
        http.oauth2Login {
            CentralLogin(centralLogin, ADMIN_ROLE).applyTo(it)
            it.loginPage(ADMIN_LOGIN_PATH)
            it.authorizationEndpoint { endpoint -> endpoint.baseUri(CENTRAL_LOGIN_ENTRY) }
            it.loginProcessingUrl(CENTRAL_LOGIN_CALLBACK)
            it.defaultSuccessUrl("/", true)
            it.failureHandler(CentralLoginFailureHandler(ADMIN_LOGIN_PATH))
        }
        http.exceptionHandling {
            it.authenticationEntryPoint(LoginUrlAuthenticationEntryPoint("$CENTRAL_LOGIN_ENTRY/${CentralLogin.NAME}"))
            it.accessDeniedHandler(redirectStaleSessionToLogin())
        }
    }

    // 세션 만료 뒤에 제출된 폼은 CSRF 토큰을 잃어 막다른 403 화면으로 끝나므로 로그인으로 보낸다.
    private fun redirectStaleSessionToLogin(): AccessDeniedHandler {
        val redirects = DefaultRedirectStrategy()
        val denied = AccessDeniedHandlerImpl()
        return AccessDeniedHandler { request, response, exception ->
            if (request.requestedSessionId != null && !request.isRequestedSessionIdValid) {
                redirects.sendRedirect(request, response, ADMIN_LOGIN_PATH)
            } else {
                denied.handle(request, response, exception)
            }
        }
    }

    private fun redirectByFailure(): AuthenticationFailureHandler {
        val redirects = DefaultRedirectStrategy()
        return AuthenticationFailureHandler { request, response, failure ->
            val state = if (failure is LockedException) "locked" else "error"
            redirects.sendRedirect(request, response, "$ADMIN_LOGIN_PATH?$state")
        }
    }
}

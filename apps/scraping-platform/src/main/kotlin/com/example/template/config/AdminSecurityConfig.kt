package com.example.template.config

import homelab.admin.login.AdminSecurityProperties
import homelab.admin.login.CentralLogin
import homelab.admin.login.CentralLoginFailureHandler
import homelab.admin.login.CentralLoginProperties
import homelab.admin.login.GuardedAuthenticationProvider
import homelab.admin.login.LoginAttemptEvents
import homelab.admin.login.LoginAttemptGuard
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.authentication.AuthenticationProvider
import org.springframework.security.authentication.LockedException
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

internal const val ADMIN_ROLE = "ROLE_ADMIN"
internal const val ADMIN_LOGIN_PATH = "/admin/login"

private const val CENTRAL_LOGIN_ENTRY = "/admin/oauth2/authorization"
private const val CENTRAL_LOGIN_CALLBACK = "/admin/login/oauth2/code/*"

private const val MAX_LOGIN_FAILURES = 5
private const val LOCK_MINUTES = 10L

private val log = LoggerFactory.getLogger(AdminSecurityConfig::class.java)

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AdminSecurityProperties::class, CentralLoginProperties::class)
class AdminSecurityConfig(
    private val properties: AdminSecurityProperties,
    private val centralLogin: CentralLoginProperties,
) {
    private val open = centralLogin.enabled || properties.enabled

    @Bean
    fun adminPasswordEncoder(): PasswordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder()

    // Stays registered without credentials, so that Spring Boot does not create its temporary account.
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
        http.securityMatcher("/", "/admin/**", "/docs/**")
        http.authorizeHttpRequests { requests ->
            if (open) {
                requests.requestMatchers(ADMIN_LOGIN_PATH).permitAll()
                requests.requestMatchers("/admin/todos", "/admin/todos/**").denyAll()
                requests.requestMatchers("/", "/admin/**", "/docs/**").hasAuthority(ADMIN_ROLE)
            }
            requests.anyRequest().denyAll()
        }
        // WebSecurityHeadersFilter owns the headers so that responses outside this chain get them too.
        http.headers { it.disable() }
        http.logout { it.logoutUrl("/admin/logout").logoutSuccessUrl("$ADMIN_LOGIN_PATH?logout") }
        when {
            centralLogin.enabled -> {
                configureCentralLogin(http)
            }

            properties.enabled -> {
                configureLogin(http, GuardedAuthenticationProvider(users, encoder, guard))
            }

            else -> {
                // This entry point calls sendError, which reaches the error page; a bare status would leave the body empty.
                http.exceptionHandling { it.authenticationEntryPoint(Http403ForbiddenEntryPoint()) }
            }
        }
        return http.build()
    }

    private fun configureLogin(
        http: HttpSecurity,
        provider: AuthenticationProvider,
    ) {
        http.authenticationProvider(provider)
        http.formLogin {
            it.loginPage(ADMIN_LOGIN_PATH)
            it.loginProcessingUrl(ADMIN_LOGIN_PATH)
            it.defaultSuccessUrl("/admin", false)
            it.failureHandler(redirectByFailure())
        }
        http.exceptionHandling { it.accessDeniedHandler(redirectStaleSessionToLogin()) }
    }

    // Goes straight to SMS, where a person who is already signed in has nothing to type. The login page only reports a logout or a refusal.
    private fun configureCentralLogin(http: HttpSecurity) {
        http.oauth2Login {
            CentralLogin(centralLogin, ADMIN_ROLE).applyTo(it)
            it.loginPage(ADMIN_LOGIN_PATH)
            it.authorizationEndpoint { endpoint -> endpoint.baseUri(CENTRAL_LOGIN_ENTRY) }
            it.loginProcessingUrl(CENTRAL_LOGIN_CALLBACK)
            it.defaultSuccessUrl("/admin", false)
            it.failureHandler(CentralLoginFailureHandler(ADMIN_LOGIN_PATH))
        }
        http.exceptionHandling {
            it.authenticationEntryPoint(LoginUrlAuthenticationEntryPoint("$CENTRAL_LOGIN_ENTRY/${CentralLogin.NAME}"))
            it.accessDeniedHandler(redirectStaleSessionToLogin())
        }
    }

    // A form left open past the session timeout has lost its CSRF token and would otherwise end on a dead-end 403 page.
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

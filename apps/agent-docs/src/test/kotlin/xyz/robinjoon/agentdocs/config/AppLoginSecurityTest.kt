package xyz.robinjoon.agentdocs.config

import io.mockk.every
import io.mockk.mockk
import jakarta.servlet.Filter
import jakarta.servlet.http.Cookie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpSession
import org.springframework.mock.web.MockServletContext
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.agentdocs.access.adapter.inbound.web.AppLoginController
import xyz.robinjoon.agentdocs.access.adapter.outbound.crypto.SecureRandomSecretSource
import xyz.robinjoon.agentdocs.access.application.AccessFixtures
import xyz.robinjoon.agentdocs.access.application.port.input.CallerUseCase
import xyz.robinjoon.agentdocs.access.application.port.input.SignInUseCase
import xyz.robinjoon.agentdocs.access.application.port.input.WebSessionUseCase
import xyz.robinjoon.agentdocs.access.application.service.AppLoginService
import xyz.robinjoon.agentdocs.workspace.application.port.input.UploadGrantUseCase
import java.net.URLDecoder

class AppLoginSecurityTest {
    private val state = "s".repeat(43)
    private val uri = "xyz.robinjoon.agentdocs.client://oauth/callback"
    private val common = """"issuer":"https://docs.example.com","redirectUri":"$uri","state":"$state""""

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import(SecurityConfig::class, AppLoginController::class)
    class Web {
        @Bean fun settings() = AccessFixtures.settings

        @Bean fun clock() = AccessFixtures.clock

        @Bean fun apps() = AppLoginService(SecureRandomSecretSource(), clock(), settings().issuer)

        @Bean fun callers() = mockk<CallerUseCase>()

        @Bean fun signIn() = mockk<SignInUseCase>()

        @Bean fun uploads() = mockk<UploadGrantUseCase>()

        @Bean fun registrations() =
            InMemoryClientRegistrationRepository(
                CommonOAuth2Provider.GITHUB
                    .getBuilder("github")
                    .clientId("fixture")
                    .clientSecret("fixture")
                    .build(),
            )

        @Bean fun sessions() =
            mockk<WebSessionUseCase> {
                every { start(AccessFixtures.ownerId) } returns "fresh"
            }
    }

    private fun mvc(context: AnnotationConfigWebApplicationContext): MockMvc {
        context.servletContext = MockServletContext()
        context.register(Web::class.java)
        context.refresh()
        return MockMvcBuilders
            .webAppContextSetup(context)
            .addFilters<DefaultMockMvcBuilder>(context.getBean("springSecurityFilterChain", Filter::class.java))
            .build()
    }

    private fun csrf(mvc: MockMvc) =
        requireNotNull(
            mvc
                .perform(get("/api/app-login/csrf"))
                .andExpect(status().isNoContent)
                .andReturn()
                .response
                .getCookie("XSRF-TOKEN"),
        )

    private fun start(
        mvc: MockMvc,
        token: Cookie,
    ): String {
        fun attempt() =
            post("/api/app-login/start")
                .cookie(token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{$common,"challenge":"E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM","method":"S256"}""")
        mvc.perform(attempt()).andExpect(status().isForbidden)
        val ticket =
            mvc
                .perform(attempt().header("X-XSRF-TOKEN", token.value))
                .andExpect(status().isOk)
                .andReturn()
                .response
        return JsonMapper
            .builder()
            .build()
            .readTree(ticket.contentAsString)
            .get("requestId")
            .stringValue()
    }

    @Test
    fun `앱이 CSRF 검증을 통과하고 일회용 코드와 검증자를 교환해야 세션을 얻는다`() {
        AnnotationConfigWebApplicationContext().use { context ->
            val mvc = mvc(context)
            val token = csrf(mvc)
            val id = start(mvc, token)
            val apps = context.getBean(AppLoginService::class.java)
            assertThat(apps.bind(id, state, "github")).isTrue()
            val callback = requireNotNull(apps.authenticated("github", AccessFixtures.owner))
            val code = callback.substringAfter("code=").substringBefore('&')

            fun exchange() =
                post("/api/app-login/exchange")
                    .cookie(token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{$common,"code":"$code","verifier":"dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"}""")
            mvc.perform(exchange()).andExpect(status().isForbidden)
            mvc
                .perform(exchange().header("X-XSRF-TOKEN", token.value))
                .andExpect(status().isNoContent)
                .andExpect(cookie().value("agent_docs_session", "fresh"))
            mvc.perform(exchange().header("X-XSRF-TOKEN", token.value)).andExpect(status().isBadRequest)
        }
    }

    @Test
    fun `Spring이 확인한 원래 브라우저 요청만 앱으로 취소를 알릴 수 있다`() {
        AnnotationConfigWebApplicationContext().use { context ->
            val mvc = mvc(context)
            val id = start(mvc, csrf(mvc))
            val redirect =
                mvc
                    .perform(get("/oauth2/authorization/github").param("app", id).param("state", state))
                    .andExpect(status().isFound)
                    .andReturn()
            val browser = requireNotNull(redirect.request.getSession(false)) as MockHttpSession
            val url = requireNotNull(redirect.response.redirectedUrl)
            val githubState = URLDecoder.decode(url.substringAfter("state=").substringBefore('&'), Charsets.UTF_8)
            assertThat(githubState).isNotEqualTo(state)

            fun reject(value: String) =
                get("/login/oauth2/code/github")
                    .param("error", "access_denied")
                    .param("error_description", "sensitive")
                    .param("state", value)
            mvc
                .perform(reject(githubState))
                .andExpect(status().isFound)
                .andExpect { assertThat(it.response.redirectedUrl).isEqualTo("/login?error=failed") }
            mvc
                .perform(reject(state).session(browser))
                .andExpect(status().isFound)
                .andExpect { assertThat(it.response.redirectedUrl).isEqualTo("/login?error=failed") }
            mvc
                .perform(reject(githubState).session(browser))
                .andExpect(status().isFound)
                .andExpect { assertThat(it.response.redirectedUrl).isEqualTo("$uri?error=access_denied&state=$state") }
            mvc
                .perform(reject(githubState).session(browser))
                .andExpect(status().isFound)
                .andExpect { assertThat(it.response.redirectedUrl).isEqualTo("/login?error=failed") }
        }
    }

    @Test
    fun `앱 요청 주소를 변조하거나 다시 방문해도 로그인 오류 화면으로만 돌아간다`() {
        AnnotationConfigWebApplicationContext().use { context ->
            val mvc = mvc(context)
            val id = start(mvc, csrf(mvc))

            fun begin() = get("/oauth2/authorization/github").param("app", id).param("state", state)
            val invalid =
                listOf(
                    begin().param("next", "https://other.example"),
                    begin().param("state", "other"),
                    begin().header("Authorization", "Basic example"),
                    get("/oauth2/authorization/github").param("app", "expired").param("state", state),
                )
            invalid.forEach { request ->
                mvc
                    .perform(request)
                    .andExpect(status().isFound)
                    .andExpect { assertThat(it.response.redirectedUrl).isEqualTo("/login?error=failed") }
            }
            mvc
                .perform(begin())
                .andExpect(status().isFound)
                .andExpect { assertThat(it.response.redirectedUrl).startsWith("https://github.com/") }
            mvc
                .perform(begin())
                .andExpect(status().isFound)
                .andExpect { assertThat(it.response.redirectedUrl).isEqualTo("/login?error=failed") }
        }
    }
}

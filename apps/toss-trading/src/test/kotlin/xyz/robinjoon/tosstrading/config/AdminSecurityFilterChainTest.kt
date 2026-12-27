package xyz.robinjoon.tosstrading.config

import org.assertj.core.api.Assertions.assertThat
import org.jsoup.Jsoup
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.mock.web.MockHttpSession
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.context.WebApplicationContext
import java.util.UUID

@SpringJUnitWebConfig(AdminSecurityProbeConfig::class)
class AdminSecurityFilterChainTest
    @Autowired
    constructor(
        context: WebApplicationContext,
    ) {
        private val mockMvc = securedMockMvc(context)

        @ParameterizedTest
        @ValueSource(strings = ["/", "/settings", "/other", "/actuator/env", "/error", "/app/private.css"])
        fun `비로그인 요청은 로그인으로 이동한다`(path: String) {
            mockMvc.perform(get(path)).andExpect(status().isFound).andExpect(redirectedUrl("/login"))
        }

        @ParameterizedTest
        @ValueSource(strings = ["/actuator/health", "/actuator/health/readiness", "/ui/tokens.css"])
        fun `상태 검사와 로그인 스타일은 공개한다`(path: String) {
            mockMvc.perform(get(path)).andExpect(status().isOk)
        }

        @Test
        fun `실제 로그인 폼에 발급된 CSRF 토큰으로 로그인하면 홈으로 이동한다`() {
            val page = mockMvc.perform(get("/login")).andExpect(status().isOk).andReturn()
            val session = page.request.session as MockHttpSession
            val form = Jsoup.parse(page.response.contentAsString).expectFirst("form[method=post]")
            val token = form.expectFirst("input[name=_csrf]").attr("value")
            assertThat(token).isNotBlank()
            assertThat(page.response.getHeader("Cache-Control")).contains("no-store")
            assertThat(page.response.getHeader("Referrer-Policy")).isEqualTo("no-referrer")
            assertThat(page.response.getHeader("Content-Security-Policy")).contains("form-action 'self'", "frame-ancestors 'none'")
            mockMvc.perform(get("/settings").session(session)).andExpect(redirectedUrl("/login"))
            mockMvc
                .perform(
                    post(form.attr("action"))
                        .session(session)
                        .param("_csrf", token)
                        .param("username", USER)
                        .param("password", password),
                ).andExpect(redirectedUrl("/"))
            mockMvc.perform(get("/").session(session)).andExpect(status().isOk)
        }

        @Test
        fun `로그인과 설정 변경은 유효한 CSRF 토큰이 필요하다`() {
            mockMvc.perform(post("/login").param("username", USER).param("password", password)).andExpect(status().isForbidden)
            val session = loggedInSession()
            mockMvc.perform(post("/settings").session(session)).andExpect(status().isForbidden)
            mockMvc.perform(post("/settings").session(session).with(csrf().useInvalidToken())).andExpect(status().isForbidden)
            mockMvc.perform(post("/settings").session(session).with(csrf())).andExpect(status().isOk)
        }

        @Test
        fun `운영자 권한이 없으면 조회와 변경을 거부한다`() {
            mockMvc.perform(get("/").with(user("guest"))).andExpect(status().isForbidden)
            mockMvc.perform(post("/settings").with(user("guest")).with(csrf())).andExpect(status().isForbidden)
        }

        @Test
        fun `세션이 만료된 폼을 제출하면 로그인으로 이동한다`() {
            mockMvc
                .perform(
                    post("/settings").with { request ->
                        request.requestedSessionId = "expired"
                        request.isRequestedSessionIdValid = false
                        request
                    },
                ).andExpect(redirectedUrl("/login"))
        }

        @Test
        fun `로그아웃은 토큰을 포함한 POST로만 세션을 종료한다`() {
            val session = loggedInSession()
            mockMvc.perform(get("/logout").session(session)).andExpect(status().isNotFound)
            mockMvc.perform(post("/logout").session(session)).andExpect(status().isForbidden)
            mockMvc.perform(get("/").session(session)).andExpect(status().isOk)
            mockMvc.perform(post("/logout").session(session).with(csrf())).andExpect(redirectedUrl("/login?logout"))
            mockMvc.perform(get("/").session(session)).andExpect(redirectedUrl("/login"))
        }

        @Test
        @ExtendWith(OutputCaptureExtension::class)
        @ResourceLock(Resources.GLOBAL)
        fun `CSRF 누락과 로그인 실패 시 입력값과 저장된 해시를 응답과 로그에 남기지 않는다`(output: CapturedOutput) {
            val secret = "secret-${UUID.randomUUID()}"
            val rejected =
                mockMvc
                    .perform(post("/settings").session(loggedInSession()).param("apiKey", secret))
                    .andExpect(status().isForbidden)
                    .andReturn()
            val failedLogin =
                mockMvc
                    .perform(formLogin("/login").user(USER).password(secret))
                    .andExpect(status().isFound)
                    .andExpect(redirectedUrl("/login?error"))
                    .andReturn()

            listOf(rejected.response, failedLogin.response).forEach { response ->
                assertThat(response.contentAsString).doesNotContain(secret, password, hash)
                response.headerNames.forEach { header ->
                    assertThat(header).doesNotContain(secret, password, hash)
                    assertThat(response.getHeaders(header)).allSatisfy { assertThat(it).doesNotContain(secret, password, hash) }
                }
            }
            assertThat(output.all).doesNotContain(secret, password, hash)
        }

        private fun loggedInSession(): MockHttpSession =
            mockMvc
                .perform(formLogin("/login").user(USER).password(password))
                .andExpect(redirectedUrl("/"))
                .andReturn()
                .request
                .session as MockHttpSession

        companion object {
            private const val USER = "operator"
            private val password = "fixture-${UUID.randomUUID()}"
            private val hash = "{bcrypt}${BCryptPasswordEncoder().encode(password)}"

            @JvmStatic
            @DynamicPropertySource
            fun credentials(registry: DynamicPropertyRegistry) {
                registry.add("app.admin.username") { USER }
                registry.add("app.admin.password") { hash }
            }
        }
    }

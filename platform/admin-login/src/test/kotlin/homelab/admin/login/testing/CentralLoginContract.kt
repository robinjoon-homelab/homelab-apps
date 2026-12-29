package homelab.admin.login.testing

import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpSession
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.util.UriComponentsBuilder
import java.net.URLDecoder

/** 브라우저와 가짜 SMS가 한 번의 로그인을 주고받는다. 각 앱은 자기 보안 체인과 경로로 이 계약을 지킨다. */
abstract class CentralLoginContract(
    private val mockMvc: MockMvc,
    private val loginPath: String,
    private val entryPath: String,
    private val callbackPath: String,
    private val protectedPath: String,
) {
    @BeforeEach
    fun resetSms() {
        sms.answer = FakeSms.Answer()
    }

    @Test
    fun `a protected page leads straight to the app sign-in at SMS`() {
        mockMvc.perform(get(protectedPath)).andExpect(redirectedUrl(entryPath))

        val request = query(startLogin(MockHttpSession()))

        assertThat(request["client_id"]).isEqualTo(FakeSms.APP_ID)
        assertThat(request["scope"]).isEqualTo("openid")
        assertThat(request["redirect_uri"]).isEqualTo(FakeSms.REDIRECT_URI)
        assertThat(request["code_challenge_method"]).isEqualTo("S256")
        assertThat(request["nonce"]).isNotBlank()
    }

    @Test
    fun `the admin gets in`() {
        val session = MockHttpSession()

        login(session).andExpect(status().isFound)

        mockMvc.perform(get(protectedPath).session(session)).andExpect(status().isOk)
    }

    @Test
    fun `someone else who signed in to SMS is turned away`() {
        sms.answer = FakeSms.Answer(githubId = "43")

        assertRefused("denied")
    }

    @Test
    fun `a person SMS no longer accepts is turned away`() {
        sms.answer = FakeSms.Answer(refused = true)

        assertRefused("denied")
    }

    @Test
    fun `a token for another app is refused`() {
        sms.answer = FakeSms.Answer(forgery = FakeSms.Forgery(audience = "another-app"))

        assertRefused("failed")
    }

    @Test
    fun `a token from another issuer is refused`() {
        sms.answer = FakeSms.Answer(forgery = FakeSms.Forgery(issuer = "https://evil.example.com"))

        assertRefused("failed")
    }

    @Test
    fun `a token signed with an unpublished key is refused`() {
        sms.answer = FakeSms.Answer(forgery = FakeSms.Forgery(key = RSAKeyGenerator(2048).keyID(FakeSms.KEY_ID).generate()))

        assertRefused("failed")
    }

    @Test
    fun `a replayed token is refused`() {
        sms.answer = FakeSms.Answer(forgery = FakeSms.Forgery(nonce = "from-an-earlier-login"))

        assertRefused("failed")
    }

    @Test
    fun `an answer nobody asked for is refused`() {
        mockMvc
            .perform(get(callbackPath).param("code", "code").param("state", "forged"))
            .andExpect(redirectedUrl("$loginPath?failed"))
    }

    @Test
    fun `the password no longer works`() {
        val session = MockHttpSession()
        mockMvc.perform(
            post(loginPath)
                .session(session)
                .with(csrf())
                .param("username", "admin")
                .param("password", "password"),
        )

        mockMvc.perform(get(protectedPath).session(session)).andExpect(redirectedUrl(entryPath))
    }

    private fun assertRefused(state: String) {
        val session = MockHttpSession()
        login(session).andExpect(redirectedUrl("$loginPath?$state"))
        mockMvc.perform(get(protectedPath).session(session)).andExpect(redirectedUrl(entryPath))
    }

    private fun login(session: MockHttpSession): ResultActions {
        val request = query(startLogin(session))
        sms.nonce = request.getValue("nonce")
        return mockMvc.perform(get(callbackPath).param("code", "code").param("state", request.getValue("state")).session(session))
    }

    private fun startLogin(session: MockHttpSession): String {
        val location =
            mockMvc
                .perform(get(entryPath).session(session))
                .andReturn()
                .response.redirectedUrl
        assertThat(location).startsWith("${FakeSms.ISSUER}/oauth2/authorize?")
        return location.orEmpty()
    }

    private fun query(address: String): Map<String, String> =
        UriComponentsBuilder
            .fromUriString(address)
            .build(true)
            .queryParams
            .mapValues { URLDecoder.decode(it.value.first(), Charsets.UTF_8) }

    companion object {
        private val sms = FakeSms()

        @JvmStatic
        @DynamicPropertySource
        fun centralLogin(registry: DynamicPropertyRegistry) = sms.settings().forEach { (name, value) -> registry.add(name) { value } }
    }
}

package xyz.robinjoon.flowbook.access.flow

import homelab.admin.login.testing.FakeSms
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.URLDecoder

/** SMS 중앙 로그인을 켠 서버다. */
@AccessServerTest
class CentralLoginTest
    @Autowired
    constructor(
        @param:LocalServerPort private val port: Int,
    ) {
        private val browser = Browser(port)

        @BeforeEach
        fun resetSms() {
            sms.answer = FakeSms.Answer()
        }

        @Test
        fun `소유자는 SMS를 거쳐 들어온다`() {
            assertThat(browser.get("/login").body()).contains("/oauth2/authorization/sms").doesNotContain("/oauth2/authorization/github")

            assertThat(signIn().location()).isEqualTo("/")

            assertThat(browser.get("/login").body()).contains("robinjoon 계정으로 로그인했습니다.")
        }

        @Test
        fun `SMS에 로그인한 다른 사람은 이름이 같아도 들어오지 못한다`() {
            sms.answer = FakeSms.Answer(githubId = "43")

            assertThat(signIn().location()).isEqualTo("/login?error=not_allowed")
            assertThat(browser.get("/login").body()).doesNotContain("계정으로 로그인했습니다.")
        }

        @Test
        fun `다른 앱에 준 토큰으로는 로그인하지 못한다`() {
            sms.answer = FakeSms.Answer(forgery = FakeSms.Forgery(audience = "another-app"))

            assertThat(signIn().location()).isEqualTo("/login?error=failed")
        }

        @Test
        fun `GitHub으로 바로 가는 길은 닫힌다`() {
            assertThat(browser.get("/oauth2/authorization/github").statusCode()).isNotEqualTo(302)
        }

        private fun signIn() =
            browser.get("/oauth2/authorization/sms").location().let { address ->
                assertThat(address).startsWith("${FakeSms.ISSUER}/oauth2/authorize?")
                val query =
                    address.substringAfter('?').split('&').associate {
                        it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8)
                    }
                sms.nonce = query.getValue("nonce")
                browser.get("/login/oauth2/code/sms?" + encoded("code" to "code", "state" to query.getValue("state")))
            }

        companion object {
            private val sms = FakeSms()

            @JvmStatic
            @DynamicPropertySource
            fun centralLogin(registry: DynamicPropertyRegistry) = sms.settings().forEach { (name, value) -> registry.add(name) { value } }
        }
    }

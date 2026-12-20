package xyz.robinjoon.agentdocs.access.application

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import xyz.robinjoon.agentdocs.access.adapter.outbound.crypto.SecureRandomSecretSource
import xyz.robinjoon.agentdocs.access.application.model.AppExchange
import xyz.robinjoon.agentdocs.access.application.model.AppLogin
import xyz.robinjoon.agentdocs.access.application.model.AppLoginError
import xyz.robinjoon.agentdocs.access.application.service.AppLoginService
import xyz.robinjoon.agentdocs.access.domain.InvalidAccessException
import java.time.Clock

class AppLoginServiceTest {
    private val clock = mockk<Clock>()
    private val issuer = AccessFixtures.settings.issuer
    private val apps = AppLoginService(SecureRandomSecretSource(), clock, issuer)
    private val android = "xyz.robinjoon.agentdocs.client://oauth/callback"
    private val desktop = "http://127.0.0.1:53001/oauth/callback"
    private val state = "s".repeat(43)
    private val challenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
    private val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"

    init {
        every { clock.instant() } returns AccessFixtures.now
    }

    private fun start(uri: String = android) = requireNotNull(apps.start(AppLogin(issuer, uri, state, challenge, "S256"))).requestId

    private fun issue(): String {
        val id = start()
        assertThat(apps.bind(id, state, "github")).isTrue()
        val callback = requireNotNull(apps.authenticated("github", AccessFixtures.owner))
        assertThat(callback).startsWith("$android?code=").endsWith("&state=$state")
        return callback.substringAfter("code=").substringBefore('&')
    }

    @Test
    fun `다른 서버와 앱 주소와 state 및 검증자로는 교환할 수 없고 정상 교환은 한 번만 가능하다`() {
        val code = issue()
        assertThat(apps.exchange(AppExchange("https://other.example", android, state, code, verifier))).isNull()
        assertThat(apps.exchange(AppExchange(issuer, desktop, state, code, verifier))).isNull()
        assertThat(apps.exchange(AppExchange(issuer, android, "other", code, verifier))).isNull()
        assertThat(apps.exchange(AppExchange(issuer, android, state, code, "x".repeat(43)))).isNull()
        assertThat(apps.authenticated("github", AccessFixtures.owner)).isNull()
        val request = AppExchange(issuer, android, state, code, verifier)
        assertThat(apps.exchange(request)).isEqualTo(AccessFixtures.ownerId)
        assertThat(apps.exchange(request)).isNull()
    }

    @Test
    fun `서버와 앱 콜백 주소 및 S256 조건을 검증한다`() {
        val invalid =
            listOf(
                android + "/extra",
                android + "?evil",
                android + "#evil",
                "xyz.robinjoon.agentdocs.client://other/callback",
                "http://localhost:1234/oauth/callback",
                "http://127.0.0.1:0/oauth/callback",
                "http://127.0.0.1:65536/oauth/callback",
                "http://127.0.0.1:1234@evil.example/oauth/callback",
                desktop + "/..",
                "https://evil.example",
            )
        invalid.forEach { uri -> assertThrows<InvalidAccessException> { start(uri) } }
        assertThrows<InvalidAccessException> { apps.start(AppLogin(issuer, android, state, challenge, "plain")) }
        assertThrows<InvalidAccessException> { apps.start(AppLogin(issuer, android, state, "bad", "S256")) }
        assertThrows<InvalidAccessException> { apps.start(AppLogin(issuer, android, "bad", challenge, "S256")) }
        assertThrows<InvalidAccessException> { apps.start(AppLogin("https://other.example", android, state, challenge, "S256")) }
    }

    @Test
    fun `서로 다른 GitHub 요청과 실패 및 에이전트 인증은 코드 발급으로 이어지지 않는다`() {
        val id = start(desktop)
        assertThat(apps.bind(id, "other", "github")).isFalse()
        assertThat(apps.bind(id, state, "github")).isTrue()
        assertThat(apps.bind(id, state, "other")).isFalse()
        assertThat(apps.authenticated("other", AccessFixtures.owner)).isNull()
        assertThat(apps.failed("github", AppLoginError.DENIED)).isEqualTo("$desktop?error=access_denied&state=$state")
        assertThat(apps.authenticated("github", AccessFixtures.owner)).isNull()
        assertThat(apps.bind(start(), state, "another")).isTrue()
        assertThat(apps.authenticated("another", AccessFixtures.agentCaller)).isNull()
    }

    @Test
    fun `인증은 600초에 만료되고 교환은 60초에 만료된다`() {
        val code = issue()
        val id = start()
        assertThat(apps.bind(start(), state, "expiring")).isTrue()
        val valid = issue()
        val before = start()
        every { clock.instant() } returns AccessFixtures.now.plusSeconds(59)
        assertThat(apps.exchange(AppExchange(issuer, android, state, valid, verifier))).isEqualTo(AccessFixtures.ownerId)
        every { clock.instant() } returns AccessFixtures.now.plusSeconds(60)
        assertThat(apps.exchange(AppExchange(issuer, android, state, code, verifier))).isNull()
        every { clock.instant() } returns AccessFixtures.now.plusSeconds(599)
        assertThat(apps.bind(before, state, "before")).isTrue()
        assertThat(apps.authenticated("before", AccessFixtures.owner)).isNotNull()
        every { clock.instant() } returns AccessFixtures.now.plusSeconds(600)
        assertThat(apps.bind(id, state, "expired")).isFalse()
        assertThat(apps.authenticated("expiring", AccessFixtures.owner)).isNull()
    }

    @Test
    fun `분당 요청 한도는 다음 분에 초기화된다`() {
        repeat(30) { start() }
        assertThat(apps.start(AppLogin(issuer, android, state, challenge, "S256"))).isNull()
        every { clock.instant() } returns AccessFixtures.now.plusSeconds(60)
        assertThat(start()).isNotBlank()
    }
}

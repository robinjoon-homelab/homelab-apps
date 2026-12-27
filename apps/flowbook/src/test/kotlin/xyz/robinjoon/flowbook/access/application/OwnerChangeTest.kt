package xyz.robinjoon.flowbook.access.application

import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatExceptionOfType
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import xyz.robinjoon.flowbook.access.AccessFixtures
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.application.model.OAuthException
import xyz.robinjoon.flowbook.access.application.model.RefreshGrant
import xyz.robinjoon.flowbook.access.application.port.output.ConnectionRepository
import xyz.robinjoon.flowbook.access.application.port.output.SecretSource
import xyz.robinjoon.flowbook.access.application.port.output.WebSessionRepository
import xyz.robinjoon.flowbook.access.application.service.AgentCallerService
import xyz.robinjoon.flowbook.access.application.service.TokenService
import xyz.robinjoon.flowbook.access.application.service.WebSessionService
import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.session.WebSession

/** 설정한 소유자가 바뀌면 이전 소유자의 로그인과 연결은 저장된 채로도 통하지 않아야 한다. */
class OwnerChangeTest {
    private val clock = AccessFixtures.clock
    private val secrets = mockk<SecretSource> { every { next() } returnsMany listOf("access", "refresh") }
    private val sessions =
        mockk<WebSessionRepository> {
            every { find(TokenHash.of("session")) } returns
                WebSession.start(TokenHash.of("session"), AccessFixtures.OWNER, AccessFixtures.now)
        }
    private val connections =
        mockk<ConnectionRepository> {
            every { findByAccess(TokenHash.of("access-one")) } returns AccessFixtures.connection()
            every { findByRefreshForUpdate(TokenHash.of("refresh-one")) } returns AccessFixtures.connection()
            justRun { update(any()) }
        }

    @ParameterizedTest
    @CsvSource("robinjoon, true", "someone-else, false")
    fun `현재 소유자의 로그인과 연결만 통한다`(
        owner: String,
        accepted: Boolean,
    ) {
        val settings = AccessSettings(owner, "https://flow.example.com")

        val signedIn = WebSessionService(sessions, secrets, settings, clock).signedIn("session")
        val caller = AgentCallerService(connections, settings, clock).callerFor("access-one")

        assertThat(signedIn != null).isEqualTo(accepted)
        assertThat(caller != null).isEqualTo(accepted)
    }

    @Test
    fun `이전 소유자의 연결이나 다른 클라이언트는 갱신할 수 없다`() {
        val changed = tokens(AccessSettings("someone-else", "https://flow.example.com"))
        val current = tokens(AccessFixtures.settings)

        assertThat(errorOf { changed.refresh(RefreshGrant(null, "refresh-one", emptyList())) }).isEqualTo("invalid_grant")
        assertThat(errorOf { current.refresh(RefreshGrant("client_other", "refresh-one", emptyList())) }).isEqualTo("invalid_grant")
        assertThat(errorOf { current.refresh(RefreshGrant(null, "refresh-one", listOf("https://other.example/mcp"))) })
            .isEqualTo("invalid_target")
        assertThat(current.refresh(RefreshGrant(null, "refresh-one", emptyList())).accessToken).isEqualTo("access_access")
    }

    private fun tokens(settings: AccessSettings) = TokenService(mockk(), connections, mockk(), secrets, settings, clock)

    private fun errorOf(action: () -> Unit): String =
        assertThatExceptionOfType(OAuthException::class.java).isThrownBy { action() }.actual().error
}

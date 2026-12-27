package xyz.robinjoon.flowbook.access.application

import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatExceptionOfType
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.flowbook.access.AccessFixtures
import xyz.robinjoon.flowbook.access.AccessFixtures.CLAUDE_CODE
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataDocument
import xyz.robinjoon.flowbook.access.application.model.ClientRegistration
import xyz.robinjoon.flowbook.access.application.model.OAuthException
import xyz.robinjoon.flowbook.access.application.port.output.ClientMetadataSource
import xyz.robinjoon.flowbook.access.application.port.output.OAuthClientRepository
import xyz.robinjoon.flowbook.access.application.port.output.SecretSource
import xyz.robinjoon.flowbook.access.application.service.ClientDirectory

class ClientDirectoryTest {
    private val clients =
        mockk<OAuthClientRepository> {
            justRun { save(any()) }
            justRun { deleteUnusedSince(any(), any()) }
        }
    private val documents = mockk<ClientMetadataSource>()
    private val secrets = mockk<SecretSource> { every { next() } returns "random" }
    private val directory = ClientDirectory(clients, documents, setOf("claude.ai"), secrets, AccessFixtures.clock)

    @Test
    fun `문서가 바뀌면 이미 아는 클라이언트도 새 내용으로 확인한다`() {
        every { clients.find(CLAUDE_CODE) } returns AccessFixtures.client
        every { documents.fetch(CLAUDE_CODE) } returns ClientMetadataDocument(CLAUDE_CODE, null, listOf("https://claude.ai/new"), null)

        val client = directory.resolve(CLAUDE_CODE)

        assertThat(client.metadata.name).isEqualTo("claude.ai")
        assertThat(client.allowsRedirect("https://claude.ai/new")).isTrue()
        assertThat(client.allowsRedirect("http://localhost/callback")).isFalse()
    }

    @Test
    fun `문서가 다른 ID를 말하거나 비밀번호를 쓰는 클라이언트면 받지 않는다`() {
        every { clients.find(any()) } returns null
        val redirects = listOf("http://localhost/callback")
        every { documents.fetch(CLAUDE_CODE) } returnsMany
            listOf(
                ClientMetadataDocument("https://claude.ai/other", "Claude Code", redirects, "none"),
                ClientMetadataDocument(CLAUDE_CODE, "Claude Code", redirects, "client_secret_basic"),
                ClientMetadataDocument(CLAUDE_CODE, "Claude Code", listOf("http://claude.ai/callback"), "none"),
            )

        assertThat(List(3) { errorOf { directory.resolve(CLAUDE_CODE) } })
            .containsExactly("invalid_client", "invalid_client_metadata", "invalid_redirect_uri")
        assertThat(errorOf { directory.resolve("client_unknown") }).isEqualTo("invalid_client")
    }

    @Test
    fun `문서 호스트는 대소문자를 가리지 않는다`() {
        every { clients.find(any()) } returns null
        every { documents.fetch(any()) } answers
            { ClientMetadataDocument(firstArg(), "Claude Code", listOf("http://localhost/callback"), "none") }
        val configured = ClientDirectory(clients, documents, setOf("Claude.AI"), secrets, AccessFixtures.clock)

        assertThat(configured.resolve(CLAUDE_CODE).host).isEqualTo("claude.ai")
        assertThat(directory.resolve("https://CLAUDE.ai/a").metadata.name).isEqualTo("Claude Code")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "https://claude.ai",
            "https://claude.ai/",
            "https://claude.ai/a/../b",
            "https://claude.ai/a#part",
            "https://user@claude.ai/a",
            "https://claude.ai/a b",
            "https:///a",
            "https://claude.ai:8443/a",
            "https://claude.ai.evil.example/a",
            "https://other.example/a",
            "https://127.0.0.1/a",
            "client_a\u0000",
        ],
    )
    fun `정한 호스트의 문서가 아니면 부르지 않고 거절한다`(clientId: String) {
        assertThat(errorOf { directory.resolve(clientId) }).isEqualTo("invalid_client")
    }

    @Test
    fun `공개 클라이언트만 등록한다`() {
        val redirects = listOf("http://127.0.0.1/callback")

        val registered = directory.register(ClientRegistration(null, redirects, null, emptyList()))

        assertThat(registered.clientId).isEqualTo("client_random")
        assertThat(registered.metadata.name).isEqualTo("MCP client")
        val refused =
            listOf(
                ClientRegistration("도구", redirects, "client_secret_post", emptyList()),
                ClientRegistration("도구", redirects, "none", listOf("client_credentials")),
                ClientRegistration("도구", emptyList(), "none", emptyList()),
                ClientRegistration("도\u200B구", redirects, "none", emptyList()),
            )
        assertThat(refused.map { errorOf { directory.register(it) } })
            .containsExactly("invalid_client_metadata", "invalid_client_metadata", "invalid_redirect_uri", "invalid_client_metadata")
    }

    private fun errorOf(action: () -> Unit): String =
        assertThatExceptionOfType(OAuthException::class.java).isThrownBy { action() }.actual().error
}

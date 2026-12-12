package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.domain.client.ClientKind
import xyz.robinjoon.agentdocs.access.domain.client.ClientMetadata
import xyz.robinjoon.agentdocs.access.domain.client.OAuthClient
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import java.time.Instant

class ExposedOAuthClientRepositoryTest {
    private val database = MigratedH2Database()
    private val clients = ExposedOAuthClientRepository()
    private val at = Instant.parse("2026-10-18T09:00:00.123456Z")

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `a client is saved again when its metadata document changes`() {
        val client =
            OAuthClient.register(
                "https://claude.ai/oauth/claude-code-client-metadata",
                ClientKind.METADATA_DOCUMENT,
                ClientMetadata.of("Claude Code", listOf("http://localhost/callback")),
                at,
            )
        database.inTransaction { clients.save(client) }

        val refreshed =
            database.inTransaction {
                clients.save(
                    client.refreshed(ClientMetadata.of("Claude Code", listOf("http://localhost/callback", "http://127.0.0.1/callback"))),
                )
            }

        assertThat(refreshed.metadata.redirectUris).containsExactly("http://localhost/callback", "http://127.0.0.1/callback")
        assertThat(database.inTransaction { clients.find(client.clientId) }).isEqualTo(refreshed)
        assertThat(database.inTransaction { clients.find("unknown") }).isNull()
    }
}

package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetId
import java.util.UUID

class ExposedAssetTransferTest {
    private val database = MigratedH2Database()
    private val fixture = TransferPersistenceFixtures(database)
    private val assets = ExposedAssetRepository()

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `exclusive ownership moves without changing bytes origin or asset identity`() {
        val original = fixture.asset(fixture.source)
        val moved = database.inTransaction { assets.update(original.moveTo(fixture.target.id)) }
        assertThat(moved).isEqualTo(original.moveTo(fixture.target.id))
        assertThat(database.inTransaction { assets.findById(original.id) }?.spaceId).isEqualTo(fixture.target.id)
    }

    @Test
    fun `an asset a removed template still refers to moves with its document`() {
        val original = fixture.asset(fixture.source)
        val template = UUID.randomUUID()
        database.execute(
            """
            INSERT INTO document_templates (id, space_id, template_version, template_name, body)
            VALUES ('$template', '${fixture.source.id}', 1, '양식', '[]');
            INSERT INTO template_asset_references (template_id, asset_id) VALUES ('$template', '${original.id}');
            """.trimIndent(),
        )

        val moved = database.inTransaction { assets.update(original.moveTo(fixture.target.id)) }

        assertThat(moved.spaceId).isEqualTo(fixture.target.id)
    }

    @Test
    fun `a shared copy keeps source metadata and shares immutable bytes`() {
        val original = fixture.asset(fixture.source)
        val copy = database.inTransaction { assets.add(original.copyTo(AssetId(UUID.randomUUID()), fixture.target.id)) }
        assertThat(copy.id).isNotEqualTo(original.id)
        assertThat(copy.content).isEqualTo(original.content)
        assertThat(copy.origin).isEqualTo(original.origin)
        assertThat(database.inTransaction { assets.findById(original.id) }).isEqualTo(original)
    }
}

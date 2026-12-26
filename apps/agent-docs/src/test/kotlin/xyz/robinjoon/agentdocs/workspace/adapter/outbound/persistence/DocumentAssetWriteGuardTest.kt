package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.jetbrains.exposed.v1.jdbc.insert
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.domain.asset.Asset
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetContent
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetId
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetMediaType
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetOrigin
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException
import xyz.robinjoon.agentdocs.workspace.domain.space.Space
import java.util.UUID

// 문서 저장소의 쓰기 검사다. 화면은 같은 스페이스에 올린, 형식이 맞는 첨부만 가리킬 수 있다. 여기서는 저장소에 남은
// 결과만 확인하고, 어떤 ID를 참조로 보는지는 ExposedDocumentAssetStoreTest가 다룬다.
class DocumentAssetWriteGuardTest {
    private val database = MigratedH2Database()
    private val fixture = TransferPersistenceFixtures(database)
    private val documents = ExposedDocumentRepository()

    @AfterEach
    fun closeDatabase() = database.close()

    private fun uploaded(
        space: Space,
        type: AssetMediaType,
    ): Asset {
        val asset =
            Asset.upload(
                AssetId(UUID.randomUUID()),
                space.id,
                AssetContent.of(type, "${type.name}-${UUID.randomUUID()}".toByteArray()),
                AssetOrigin("draw.${type.extension}", null, PersistenceFixtures.person, PersistenceFixtures.at),
            )
        return database.inTransaction { insertAsset(asset) }
    }

    @Test
    fun `a retained document cannot add a known asset after exclusive ownership has moved`() {
        val moved = fixture.asset(fixture.target)
        val doc =
            PersistenceFixtures.document(
                fixture.source.id,
                "new",
                listOf(described("[file](asset:${moved.id})")),
            )
        assertThatThrownBy { database.inTransaction { documents.add(doc, PersistenceFixtures.revisionOf(doc)) } }
            .isInstanceOf(InvalidDocumentException::class.java)
        assertThat(database.inTransaction { documents.findById(doc.id) }).isNull()
    }

    private fun described(description: String): FlowDesignBlock =
        PersistenceFixtures.screen("page01", "Page").let { it.withFields(it.fields + ("description" to description)) }

    @Test
    fun `design icons must be uploaded SVGs within the document space`() {
        val svg = uploaded(fixture.source, AssetMediaType.SVG)
        val png = uploaded(fixture.source, AssetMediaType.PNG)
        val foreign = uploaded(fixture.target, AssetMediaType.SVG)
        val saved = saveDesign(svg.id)
        assertThat(saved.blocks).hasSize(2)
        val stored = database.inTransaction { storedRevisions(saved.id).single() }
        assertThat(stored[DocumentRevisionsTable.body]).contains(svg.id.toString())
        assertThat(RevisionRows.revision(stored).content.blocks).isEqualTo(saved.blocks)
        for (id in listOf(png.id, foreign.id, AssetId(UUID.randomUUID()))) {
            assertThatThrownBy { saveDesign(id) }.isInstanceOf(InvalidDocumentException::class.java)
        }
    }

    private fun saveDesign(icon: AssetId): Document {
        val draft = PersistenceFixtures.document(fixture.source.id, "icons-$icon")
        val settings = FlowDesignBlock.parse(BlockId("settings"), """{"kind":"settings","id":"defaults","modelVersion":4}""")
        val screen =
            FlowDesignBlock.parse(
                BlockId("screen01"),
                """{"kind":"screen","id":"home","code":"F-01",
            "root":{"kind":"icon","id":"search","icon":{"svgAsset":"$icon"}}}""",
            )
        val doc = Document.create(draft.id, draft.header, listOf(settings, screen), PersistenceFixtures.at)
        return database.inTransaction { documents.add(doc, PersistenceFixtures.revisionOf(doc)) }
    }

    @Test
    fun `after a transfer a new revision of the screen is stored through bindings to copies of the right type`() {
        val icon = uploaded(fixture.source, AssetMediaType.SVG)
        val iconCopy = uploaded(fixture.target, AssetMediaType.SVG)
        val moved = fixture.document(fixture.target, "moved", "[아이콘](asset:${icon.id})")
        database.inTransaction {
            DocumentAssetBindingsTable.insert {
                it[documentId] = moved.id.value
                it[referencedAssetId] = icon.id.value
                it[storedAssetId] = iconCopy.id.value
            }
        }
        val edited =
            moved.revise(moved.header, moved.blocks + PersistenceFixtures.screen("para01", "메모"), PersistenceFixtures.at.plusSeconds(5))

        val updated = database.inTransaction { documents.update(edited, PersistenceFixtures.revisionOf(edited), amended = false) }

        assertThat(updated.blocks).containsExactlyElementsOf(edited.blocks)
    }
}

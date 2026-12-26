package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentAssetBinding
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetMediaType
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowAppearance
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowBehavior
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowControls
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDescription
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowElement
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowPlacement
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowRules
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown
import java.util.UUID

class ExposedDocumentAssetStoreTest {
    private val database = MigratedH2Database()
    private val fixture = TransferPersistenceFixtures(database)
    private val store = ExposedDocumentAssetStore()

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `references include historical body and comment edits but exclude escaped and code examples`() {
        val historical = fixture.asset(fixture.source)
        val comment = fixture.asset(fixture.source)
        val edited = fixture.asset(fixture.source)
        val literal = fixture.asset(fixture.source)
        val doc = fixture.document(fixture.source, "one", "![old](asset:${historical.id})")
        database.inTransaction {
            DocumentsTable.update({ DocumentsTable.id eq doc.id.value }) {
                it[body] =
                    BlockMarkdown.write(PersistenceFixtures.flow(PersistenceFixtures.screen("page01", "Page")), true)
            }
        }
        fixture.comment(
            doc,
            "[old](asset:${comment.id})",
            "[new](asset:${edited.id}) `[code](asset:${literal.id})` \\[escaped](asset:${literal.id})",
        )
        assertThat(database.inTransaction { store.references(doc.id) }).containsExactlyInAnyOrder(historical.id, comment.id, edited.id)
    }

    @Test
    fun `a drawing's SVG and scene both count as references of an ordinary document, in its latest body and in history`() {
        val svg = fixture.asset(fixture.source, AssetMediaType.SVG)
        val scene = fixture.asset(fixture.source, AssetMediaType.EXCALIDRAW)
        val oldSvg = fixture.asset(fixture.source, AssetMediaType.SVG)
        val oldScene = fixture.asset(fixture.source, AssetMediaType.EXCALIDRAW)
        val current = ordinary("current", "![흐름](asset:${svg.id} \"excalidraw asset:${scene.id}\")")
        val past = ordinary("past", "![흐름](asset:${oldSvg.id} \"excalidraw asset:${oldScene.id}\")")
        database.inTransaction { DocumentsTable.update({ DocumentsTable.id eq past.value }) { it[body] = "No current attachment" } }

        assertThat(database.inTransaction { store.references(current) }).containsExactlyInAnyOrder(svg.id, scene.id)
        assertThat(database.inTransaction { store.references(past) }).containsExactlyInAnyOrder(oldSvg.id, oldScene.id)
        assertThat(database.inTransaction { store.spaceOf(current) }).isEqualTo(fixture.source.id)
        assertThat(database.inTransaction { store.spaceOf(DocumentId(UUID.randomUUID())) }).isNull()
    }

    @Test
    fun `flow image elements count as references of their flow document`() {
        val image = fixture.asset(fixture.source)
        val doc = fixture.document(fixture.source, "flow", "No current attachment")
        val element =
            FlowElement(
                BlockId("image1"),
                FlowAppearance.of("image", null, null, null),
                FlowPlacement(0, 0, 200, 100),
                FlowDescription("화면 캡처", "asset:${image.id}", ""),
                FlowBehavior.of(FlowControls(false, null, false), emptyList(), emptyList()),
            )
        val body = BlockMarkdown.write(FlowRules.initial("phone", "M") + element, annotated = true)
        database.inTransaction {
            DocumentsTable.update({ DocumentsTable.id eq doc.id.value }) {
                it[DocumentsTable.body] = body
            }
        }

        assertThat(database.inTransaction { store.references(doc.id) }).containsExactly(image.id)
    }

    @Test
    fun `sharing resolves actual bindings and keeps even retained bindings conservative`() {
        val original = fixture.asset(fixture.source)
        val copy = fixture.asset(fixture.target)
        val moving = fixture.document(fixture.target, "moving", "[file](asset:${original.id})")
        val staying = fixture.document(fixture.target, "staying", "No current attachment")
        database.inTransaction {
            store.bind(
                listOf(
                    DocumentAssetBinding(
                        moving.id,
                        original.id,
                        copy.id,
                    ),
                    DocumentAssetBinding(
                        staying.id,
                        original.id,
                        copy.id,
                    ),
                ),
            )
        }
        assertThat(database.inTransaction { store.sharedOutside(setOf(copy.id), setOf(moving.id)) }).containsExactly(copy.id)
        assertThat(database.inTransaction { store.sharedOutside(setOf(original.id), setOf(moving.id)) }).isEmpty()
        assertThat(database.inTransaction { store.sharedOutside(setOf(copy.id), setOf(moving.id, staying.id)) }).isEmpty()
    }

    @Test
    fun `a design icon counts as a document asset reference`() {
        val icon = fixture.asset(fixture.source, AssetMediaType.SVG)
        val draft = PersistenceFixtures.document(fixture.source.id, "icons")
        val settings = FlowDesignBlock.parse(BlockId("settings"), """{"kind":"settings","id":"defaults","modelVersion":4}""")
        val screen =
            FlowDesignBlock.parse(
                BlockId("screen01"),
                """{"kind":"screen","id":"home","code":"F-01","root":{"kind":"icon","id":"search","icon":{"svgAsset":"${icon.id}"}}}""",
            )
        val flow = Document.create(draft.id, draft.header, listOf(settings, screen), PersistenceFixtures.at)
        database.inTransaction { insertDocument(flow) }

        assertThat(database.inTransaction { store.references(flow.id) }).containsExactly(icon.id)
    }

    @Test
    fun `an asset an ordinary document shows or once showed is shared, so moving a screen flow copies it`() {
        val shown = fixture.asset(fixture.source)
        val earlier = fixture.asset(fixture.source)
        val commented = fixture.asset(fixture.source)
        val exclusive = fixture.asset(fixture.source)
        val moving = fixture.document(fixture.source, "moving", "![첨부](asset:${exclusive.id})")
        val staying = ordinary("staying", "![예전](asset:${earlier.id})")
        database.inTransaction {
            DocumentsTable.update({ DocumentsTable.id eq staying.value }) { it[body] = "<!-- b:imag01 h:0 -->\n![지금](asset:${shown.id})" }
        }
        fixture.comment(staying, "[근거](asset:${commented.id})")

        val candidates = setOf(shown.id, earlier.id, commented.id, exclusive.id)
        val seen = database.inTransaction { store.sharedOutside(candidates, setOf(moving.id)) }

        assertThat(seen).containsExactlyInAnyOrder(shown.id, earlier.id, commented.id)
    }

    @Test
    fun `a table cell suggestion left on an ordinary document blocks neither moving a screen flow nor reading its images`() {
        val shown = fixture.asset(fixture.source)
        val current = fixture.asset(fixture.source)
        val proposed = fixture.asset(fixture.source)
        val exclusive = fixture.asset(fixture.source)
        val moving = fixture.document(fixture.source, "moving", "![첨부](asset:${exclusive.id})")
        val staying = ordinary("staying", "![지금](asset:${shown.id})")
        suggestOnCell(staying, "[전](asset:${current.id})", "[후](asset:${proposed.id})")

        val candidates = setOf(shown.id, current.id, proposed.id, exclusive.id)
        val shared = database.inTransaction { store.sharedOutside(candidates, setOf(moving.id)) }
        val readable = database.inTransaction { store.references(staying) }

        assertThat(shared).containsExactlyInAnyOrder(shown.id, current.id, proposed.id)
        assertThat(readable).containsExactlyInAnyOrder(shown.id, current.id, proposed.id)
    }

    // 표 셀 앵커는 이제 만들 수 없으므로 예전에 저장하던 JSON을 그대로 넣는다.
    private fun suggestOnCell(
        document: DocumentId,
        before: String,
        after: String,
    ) {
        val thread = fixture.comment(document, "수정 제안")
        val comment = thread.comments.single().id
        val anchor = """{"kind":"cell","block":"table1","row":"row001","column":"colm01","quote":"전"}"""
        val suggestion =
            """{"comment":"$comment","anchor":$anchor,"hash":"abcdef01","before":"$before","after":"$after","decision":null}"""
        database.inTransaction {
            ThreadsTable.update({ ThreadsTable.id eq thread.id.value }) {
                it[anchorKind] = "CELL"
                it[collaboration] = """{"claim":null,"reactions":[],"suggestions":[$suggestion]}"""
            }
        }
    }

    private fun ordinary(
        path: String,
        body: String,
    ): DocumentId = database.inTransaction { insertOrdinaryDocument(fixture.source.id, path, body) }

    @Test
    fun `binding replacement preserves logical identity and document purge cascades its bindings`() {
        val original = fixture.asset(fixture.source)
        val first = fixture.asset(fixture.target)
        val second = fixture.asset(fixture.target)
        val doc = fixture.document(fixture.target, "one", "[file](asset:${original.id})", false)
        database.inTransaction { store.bind(listOf(DocumentAssetBinding(doc.id, original.id, first.id))) }
        database.inTransaction { store.bind(listOf(DocumentAssetBinding(doc.id, original.id, second.id))) }
        assertThat(database.inTransaction { store.bindings(setOf(doc.id)) }).containsExactly(
            DocumentAssetBinding(
                doc.id,
                original.id,
                second.id,
            ),
        )
        database.inTransaction { DocumentsTable.deleteWhere { id eq doc.id.value } }
        assertThat(database.inTransaction { store.bindings(setOf(doc.id)) }).isEmpty()
    }
}

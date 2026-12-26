package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.agent
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.at
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.document
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.flow
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.revisionOf
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.space
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentFilter
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentHead
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentListPosition
import xyz.robinjoon.agentdocs.workspace.application.model.PendingRevision
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentPath
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentProperties
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentStatus
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowAction
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowAppearance
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowBehavior
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowControls
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDescription
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowElement
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowFrame
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowPlacement
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowScreen
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowSettings
import xyz.robinjoon.agentdocs.workspace.domain.document.PathTakenException
import xyz.robinjoon.agentdocs.workspace.domain.document.history.RevisionChange
import xyz.robinjoon.agentdocs.workspace.domain.document.history.RevisionKind
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown
import java.util.UUID

class ExposedDocumentRepositoryTest {
    private val database = MigratedH2Database()
    private val documents = ExposedDocumentRepository()
    private val space = database.inTransaction { insertSpace(space("agent-docs")) }

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `every block type round trips with its ids and the first revision holds the same content`() {
        val design = document(space.id, "design/blocks", listOf(screen("page01", "첫 화면"), screen("page02", "둘째 화면")))
        val screen =
            FlowScreen(BlockId("legacy01"), "M-01", "로그인", "앱을 연다", FlowFrame("custom", 360, 740), "설명 첫 줄\n둘째 줄")
        val button =
            FlowElement(
                BlockId("legacy02"),
                FlowAppearance.of("button", "primary", null, null),
                FlowPlacement(10, 20, 120, 40),
                FlowDescription("확인 · 계속", "값", "- 누르면 이동"),
                FlowBehavior.of(FlowControls(true, "actions", false), listOf(FlowAction("누름", "M-01", "popup")), listOf("비활성")),
            )
        val legacy =
            Document.create(
                DocumentId(UUID.randomUUID()),
                design.header.copy(path = DocumentPath("design/legacy")),
                listOf(FlowSettings(BlockId("legacy00"), "phone", "M", 2), screen, button),
                at,
            )

        listOf(design, legacy).forEach { created ->
            val stored = database.inTransaction { documents.add(created, revisionOf(created)) }

            assertThat(stored).isEqualTo(created)
            val body = BlockMarkdown.write(created.blocks, annotated = true)
            val row = database.inTransaction { DocumentsTable.selectAll().where { DocumentsTable.id eq created.id.value }.single() }
            assertThat(row[DocumentsTable.body]).isEqualTo(body)
            assertThat(row[DocumentsTable.type]).isEqualTo("flow")
            val history = database.inTransaction { storedRevisions(created.id).single() }
            assertThat(history[DocumentRevisionsTable.body]).isEqualTo(body)
            assertThat(history[DocumentRevisionsTable.type]).isEqualTo("flow")
            assertThat(RevisionRows.revision(history)).isEqualTo(revisionOf(created))
        }
    }

    @Test
    fun `pending edits update content versions while confirmed history remains immutable`() {
        val created = document(space.id, "notes", listOf(screen("para01", "one")))
        database.inTransaction { documents.add(created, revisionOf(created)) }
        val typed = created.amend(created.header, flow(screen("para01", "two")), at.plusSeconds(5))
        val pending = revisionOf(typed).copy(number = 2)
        database.inTransaction { documents.savePending(typed, pending) }
        val continued = typed.amend(typed.header, flow(screen("para01", "three")), at.plusSeconds(10))
        val incoming = revisionOf(continued)
        val latest = incoming.copy(number = 2, change = pending.change.amendedWith(incoming.change, incoming.change.summary))
        database.inTransaction { documents.savePending(continued, latest) }

        assertThat(database.inTransaction { documents.findById(created.id) }).isEqualTo(continued)
        assertThat(continued.version).isEqualTo(3)
        assertThat(continued.revision).isEqualTo(1)
        val stored = database.inTransaction { documents.pending(created.id) }
        assertThat(stored).isEqualTo(PendingRevision(latest.number, latest.version, latest.change))
        val history = database.inTransaction { storedRevisions(created.id) }
        assertThat(history.map { it[DocumentRevisionsTable.pending] }).containsExactly(false, true)
        assertThat(history.map { it[DocumentRevisionsTable.version] }).containsExactly(1, 3)
        assertThat(history.map(RevisionRows::revision)).containsExactly(revisionOf(created), latest)

        val confirmed = database.inTransaction { documents.confirmPending(continued, requireNotNull(stored)) }

        assertThat(confirmed.revision).isEqualTo(2)
        assertThat(confirmed.version).isEqualTo(3)
        assertThat(database.inTransaction { documents.pending(created.id) }).isNull()
        val after = database.inTransaction { storedRevisions(created.id) }
        assertThat(after.map { it[DocumentRevisionsTable.pending] }).containsExactly(false, false)
        assertThat(after.map(RevisionRows::revision)).containsExactly(revisionOf(created), latest)
        assertThat(database.inTransaction { documents.findById(created.id) }).isEqualTo(confirmed)
    }

    @Test
    fun `a pending revision another write already confirmed is not counted twice`() {
        val created = document(space.id, "notes", listOf(screen("para01", "one")))
        database.inTransaction { documents.add(created, revisionOf(created)) }
        val typed = created.amend(created.header, flow(screen("para01", "two")), at.plusSeconds(5))
        database.inTransaction { documents.savePending(typed, revisionOf(typed).copy(number = 2)) }
        val read = requireNotNull(database.inTransaction { documents.pending(created.id) })
        database.inTransaction { documents.confirmPending(typed, read) }

        val late = database.inTransaction { documents.confirmPending(typed, read) }

        assertThat(late).isEqualTo(typed)
        assertThat(database.inTransaction { documents.findById(created.id) }?.revision).isEqualTo(2)
    }

    @Test
    fun `an amendment cannot overwrite a confirmed revision`() {
        val created = document(space.id, "notes", listOf(screen("para01", "one")))
        database.inTransaction { documents.add(created, revisionOf(created)) }
        val changed = created.amend(created.header, flow(screen("para01", "replacement")), at.plusSeconds(1))

        assertThatThrownBy { database.inTransaction { documents.update(changed, revisionOf(changed), amended = true) } }
            .isInstanceOf(IllegalStateException::class.java)
        assertThat(database.inTransaction { storedRevisions(created.id).map(RevisionRows::revision) }).containsExactly(revisionOf(created))
        assertThat(database.inTransaction { documents.findById(created.id) }).isEqualTo(created)
    }

    @Test
    fun `pending expiry includes exactly thirty idle seconds and ten minutes total`() {
        val idle = document(space.id, "idle")
        val capped = document(space.id, "capped")
        val active = document(space.id, "active")
        database.inTransaction {
            listOf(idle, capped, active).forEach { documents.add(it, revisionOf(it)) }
            val idleEdit = idle.amend(idle.header, flow(screen("para01", "idle")), at)
            documents.savePending(idleEdit, revisionOf(idleEdit).copy(number = 2))
            val cappedEdit = capped.amend(capped.header, flow(screen("para01", "capped")), at.plusSeconds(29))
            val cappedRevision =
                revisionOf(cappedEdit).let {
                    it.copy(
                        number = 2,
                        change =
                            RevisionChange.restore(
                                it.change.origin,
                                it.change.summary,
                                it.change.changedBlocks,
                                it.change.period.copy(createdAt = at.minusSeconds(570)),
                            ),
                    )
                }
            documents.savePending(cappedEdit, cappedRevision)
            val activeEdit = active.amend(active.header, flow(screen("para01", "active")), at.plusSeconds(1))
            documents.savePending(activeEdit, revisionOf(activeEdit).copy(number = 2))
        }

        // UUID 문자열 순서가 DB의 uuid 순서와 같다.
        val expired = listOf(idle.id, capped.id).sortedBy { it.value.toString() }
        val now = at.plusSeconds(30)
        assertThat(database.inTransaction { documents.expiredPending(at.plusSeconds(29), null, 10) }).isEmpty()
        assertThat(database.inTransaction { documents.expiredPending(now, null, 10) }).containsExactlyElementsOf(expired)
        assertThat(database.inTransaction { documents.expiredPending(now, null, 1) }).containsExactly(expired.first())
        assertThat(database.inTransaction { documents.expiredPending(now, expired.first(), 10) }).containsExactly(expired.last())
        assertThat(database.inTransaction { documents.expiredPending(now, expired.last(), 10) }).isEmpty()
        assertThat(database.inTransaction { documents.lockIfFree(idle.id)?.id }).isEqualTo(idle.id)
    }

    @Test
    fun `a revision keeps what made it`() {
        val created = document(space.id, "restored", listOf(screen("para01", "one")))
        database.inTransaction { documents.add(created, revisionOf(created)) }
        val restored = created.revise(created.header, flow(screen("para01", "zero")), at.plusSeconds(5))
        val restore = revisionOf(restored).let { it.copy(change = it.change.withKind(RevisionKind.RESTORE)) }

        database.inTransaction { documents.update(restored, restore, amended = false) }

        val history = database.inTransaction { storedRevisions(created.id) }
        assertThat(history.map { it[DocumentRevisionsTable.kind] }).containsExactly(RevisionKind.EDIT, RevisionKind.RESTORE)
    }

    @Test
    fun `a block mark follows the latest change and disappears with the block`() {
        val created = document(space.id, "notes", listOf(screen("para01", "one"), screen("para02", "two")))
        database.inTransaction { documents.add(created, revisionOf(created)) }
        val revised = created.revise(created.header, flow(screen("para01", "one!")), at.plusSeconds(5))

        database.inTransaction {
            documents.update(
                revised,
                revisionOf(revised, agent, listOf(revised.blocks.last().id)),
                amended = false,
            )
        }

        val marks = database.inTransaction { DocumentBlockMarksTable.selectAll().toList() }
        assertThat(marks.map { it[DocumentBlockMarksTable.blockId] }).containsExactlyInAnyOrder("config", "para01")
        val mark = marks.single { it[DocumentBlockMarksTable.blockId] == "para01" }
        assertThat(mark[DocumentBlockMarksTable.documentId]).isEqualTo(created.id.value)
        assertThat(mark[DocumentBlockMarksTable.revision]).isEqualTo(2)
        assertThat(DocumentBlockMarksTable.actor.read(mark)).isEqualTo(agent)
    }

    @Test
    fun `a path is unique among live documents but a trashed document frees it`() {
        val first = document(space.id, "notes")
        database.inTransaction { documents.add(first, revisionOf(first)) }

        assertThatThrownBy { database.inTransaction { documents.add(document(space.id, "notes"), revisionOf(first)) } }
            .isInstanceOf(PathTakenException::class.java)
        val trashed = requireNotNull(first.trash(at.plusSeconds(1)))
        database.inTransaction { documents.update(trashed, revisionOf(trashed), amended = false) }
        val second = document(space.id, "notes")
        database.inTransaction { documents.add(second, revisionOf(second)) }
        assertThat(database.inTransaction { documents.liveIdsAt(space.id, listOf(DocumentPath("notes"))) })
            .isEqualTo(mapOf(DocumentPath("notes") to second.id))
    }

    @Test
    fun `live ids at several paths come back in one lookup without trashed documents or other spaces`() {
        val other = database.inTransaction { insertSpace(space("other")) }
        val notes = document(space.id, "notes")
        val retry = document(space.id, "notes/retry")
        val elsewhere = document(other.id, "plans")
        val gone = document(space.id, "plans")
        listOf(notes, retry, elsewhere, gone).forEach { created -> database.inTransaction { documents.add(created, revisionOf(created)) } }
        val trashed = requireNotNull(gone.trash(at.plusSeconds(1)))
        database.inTransaction { documents.update(trashed, revisionOf(trashed), amended = false) }

        val holders =
            database.inTransaction {
                documents.liveIdsAt(space.id, listOf("notes", "notes/retry", "plans", "empty").map(::DocumentPath))
            }

        assertThat(holders).containsExactlyInAnyOrderEntriesOf(
            mapOf(DocumentPath("notes") to notes.id, DocumentPath("notes/retry") to retry.id),
        )
        assertThat(database.inTransaction { documents.liveIdsAt(space.id, emptyList()) }).isEmpty()
        // 바인드 한도를 넘는 목록은 나눠 읽는다. 찾을 경로를 첫 조각과 둘째 조각에 하나씩 둔다.
        val many =
            listOf(DocumentPath("notes")) + (1 until BindLimits.MAX_IN_LIST).map { DocumentPath("missing/$it") } +
                DocumentPath("notes/retry")
        assertThat(database.inTransaction { documents.liveIdsAt(space.id, many) }).containsExactlyInAnyOrderEntriesOf(holders)
    }

    @Test
    fun `the list filters by trash, status, tag, and folder and names who changed each document last`() {
        val tagged =
            document(space.id, "payments/retry").let { draft ->
                draft.revise(
                    draft.header.copy(properties = DocumentProperties.of(listOf("api", "v2"), DocumentStatus.IN_REVIEW, null)),
                    draft.blocks,
                    at,
                )
            }
        database.inTransaction { documents.add(tagged, revisionOf(tagged, agent)) }
        val other = document(space.id, "payments_old/notes")
        database.inTransaction { documents.add(other, revisionOf(other)) }

        val inFolder = database.inTransaction { documents.list(setOf(space.id), DocumentFilter(null, null, "payments", false), 10) }
        val byTag =
            database.inTransaction {
                documents.list(
                    setOf(space.id),
                    DocumentFilter(DocumentStatus.IN_REVIEW, "v2", null, false),
                    10,
                )
            }
        val byPartialTag = database.inTransaction { documents.list(setOf(space.id), DocumentFilter(null, "v", null, false), 10) }

        assertThat(inFolder.map { it.id }).containsExactly(tagged.id)
        assertThat(byTag.single().updatedBy).isEqualTo(agent)
        assertThat(byPartialTag).isEmpty()
        assertThat(database.inTransaction { documents.list(setOf(space.id), DocumentFilter(null, null, null, true), 10) }).isEmpty()
    }

    @Test
    fun `continuation keeps the same folder and returns timestamp ties without duplicates`() {
        val children = (1..4).map { document(space.id, "payments/$it") }
        val sibling = document(space.id, "payments-other/child")
        database.inTransaction { (children + sibling).forEach { documents.add(it, revisionOf(it)) } }
        val filter = DocumentFilter(null, null, "payments", false)
        val first = database.inTransaction { documents.list(setOf(space.id), filter, 2) }
        val last = first.last()
        val after = DocumentListPosition(last.lifecycle.updatedAt, last.id.value)
        val second = database.inTransaction { documents.list(setOf(space.id), filter.copy(after = after), 3) }

        assertThat(first + second).hasSize(4)
        assertThat((first + second).map { it.id }).containsExactlyInAnyOrderElementsOf(children.map { it.id })
    }

    @Test
    fun `rows removed features left behind do not stop a document from being saved, moved to another space or deleted`() {
        val fixture = TransferPersistenceFixtures(database)
        val created = fixture.document(fixture.source, "notes", "one")
        val thread = fixture.comment(created, "note", "edit")
        // 라이프사이클과 편집 시간 기능은 없어졌지만 그 행은 남아 있다. V35가 넣은 기본 정의에 문서를 배정해 둔다.
        database.execute(
            """
            INSERT INTO lifecycle_assignments (document_id, definition_id, state_id, version)
            VALUES ('${created.id}', '2bfef01b-a5f9-4cc9-a586-8e5d2cda1801', '7a800076-4571-49e4-9ae0-59f63cfc9c01', 1);
            INSERT INTO edit_session_inputs (document_id, version, batch_id) VALUES ('${created.id}', 1, '${UUID.randomUUID()}');
            """.trimIndent(),
        )

        val saved = created.revise(created.header.copy(title = "새 제목"), created.blocks, at.plusSeconds(1))
        val moved = saved.transfer(fixture.target.id, DocumentPath("moved"), at.plusSeconds(2))
        database.inTransaction { documents.update(saved, revisionOf(saved), amended = false) }
        database.inTransaction { documents.update(moved, revisionOf(moved), amended = false) }
        assertThat(database.inTransaction { documents.findById(created.id) }).isEqualTo(moved)
        assertThat(countOf("lifecycle_assignments")).isOne()

        database.inTransaction { documents.delete(created.id) }

        assertThat(database.inTransaction { documents.findById(created.id) }).isNull()
        database.inTransaction {
            assertThat(DocumentsTable.selectAll().count()).isZero()
            assertThat(storedRevisions(created.id)).isEmpty()
            assertThat(ThreadsTable.selectAll().where { ThreadsTable.id eq thread.id.value }.count()).isZero()
            assertThat(ThreadCommentsTable.selectAll().count()).isZero()
        }
        assertThat(countOf("lifecycle_assignments")).isZero()
        assertThat(countOf("lifecycle_definitions")).isOne()
    }

    private fun countOf(table: String): Long =
        database.inTransaction {
            requireNotNull(TransactionManager.current().exec("SELECT COUNT(*) FROM $table") { rows -> rows.next().let { rows.getLong(1) } })
        }

    @Test
    fun `an ordinary document left in the database is invisible to every lookup a write starts from`() {
        val flow = document(space.id, "notes/flow")
        database.inTransaction { documents.add(flow, revisionOf(flow)) }
        val live = database.inTransaction { insertOrdinaryDocument(space.id, "notes", "<!-- b:para01 h:00000000 -->\n본문") }
        val trashedAt = at.minusSeconds(40 * 86_400L)
        val trashed = database.inTransaction { insertOrdinaryDocument(space.id, "notes/old", "본문", trashedAt) }
        val typing = database.inTransaction { insertOrdinaryDocument(space.id, "notes/typing", "본문") }
        database.inTransaction {
            DocumentRevisionsTable.update({ DocumentRevisionsTable.documentId eq typing.value }) { it[pending] = true }
        }
        val notes = DocumentPath("notes")

        database.inTransaction {
            assertThat(documents.findById(live)).isNull()
            assertThat(documents.findByIds(listOf(live, flow.id)).map { it.id }).containsExactly(flow.id)
            assertThat(documents.findHead(live)).isNull()
            assertThat(documents.findHeads(listOf(live, flow.id)).map { it.id }).containsExactly(flow.id)
            assertThat(documents.findByIdForUpdate(live)).isNull()
            assertThat(documents.lockIfFree(live)).isNull()
            assertThat(documents.lockLiveUnder(space.id, notes).map { it.id }).containsExactly(flow.id)
            assertThat(documents.lockTrashedUnder(space.id, notes)).isEmpty()
            assertThat(documents.lockTrashedTogether(space.id, notes, trashedAt)).isEmpty()
            assertThat(documents.lockLastTrashedAt(space.id, DocumentPath("notes/old"))).isNull()
            assertThat(documents.trashedBefore(at)).isEmpty()
            assertThat(documents.expiredPending(at.plusSeconds(3_600), null, 10)).isEmpty()
        }
        // 경로는 일반 문서도 차지하므로 같은 경로에 새 문서를 둘 수 없다.
        assertThat(database.inTransaction { documents.liveIdsAt(space.id, listOf(notes)) }).isEqualTo(mapOf(notes to live))
        val listed = DocumentFilter(null, null, null, false)
        assertThat(database.inTransaction { documents.list(setOf(space.id), listed, 1) }.map { it.id }).containsExactly(flow.id)
        val withOrdinary = database.inTransaction { documents.list(setOf(space.id), listed.copy(ordinary = true), 10) }
        assertThat(withOrdinary.map { it.id to it.header.type })
            .containsExactlyInAnyOrder(flow.id to "flow", live to "doc", typing to "doc")
        val trash = database.inTransaction { documents.list(setOf(space.id), listed.copy(trashed = true, ordinary = true), 10) }
        assertThat(trash.map { it.id }).containsExactly(trashed)
    }

    @Test
    fun `documents found by ids keep the order asked for and skip missing ones`() {
        val first = document(space.id, "a")
        val second = document(space.id, "b")
        database.inTransaction { documents.add(first, revisionOf(first)) }
        database.inTransaction { documents.add(second, revisionOf(second)) }

        assertThat(
            database
                .inTransaction {
                    documents.findByIds(listOf(second.id, document(space.id, "c").id, first.id))
                }.map { it.id },
        ).containsExactly(second.id, first.id)
        assertThat(database.inTransaction { documents.trashedBefore(at.plusSeconds(60)) }).isEmpty()
    }

    @Test
    fun `heads hold the stored header and lifecycle, keep the order asked for, and skip missing ones`() {
        val live = document(space.id, "a", listOf(screen("para01", "body")))
        val trashed = requireNotNull(document(space.id, "b").trash(at.plusSeconds(1)))
        database.inTransaction { listOf(live, trashed).forEach { documents.add(it, revisionOf(it)) } }
        val missing = document(space.id, "c").id

        val heads = database.inTransaction { documents.findHeads(listOf(trashed.id, missing, live.id)) }

        assertThat(heads).containsExactly(
            DocumentHead(trashed.id, trashed.header, trashed.lifecycle),
            DocumentHead(live.id, live.header, live.lifecycle),
        )
        assertThat(database.inTransaction { documents.findHead(live.id) }).isEqualTo(DocumentHead(live.id, live.header, live.lifecycle))
        assertThat(database.inTransaction { documents.findHead(missing) }).isNull()
        assertThat(database.inTransaction { documents.findHeads(emptyList()) }).isEmpty()
    }
}

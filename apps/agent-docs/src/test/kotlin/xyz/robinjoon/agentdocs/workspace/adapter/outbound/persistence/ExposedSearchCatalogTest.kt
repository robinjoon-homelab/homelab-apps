package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.at
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.document
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.person
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.space
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.thread.Anchor
import xyz.robinjoon.agentdocs.workspace.domain.thread.Comment
import xyz.robinjoon.agentdocs.workspace.domain.thread.CommentId
import xyz.robinjoon.agentdocs.workspace.domain.thread.CommentThread
import xyz.robinjoon.agentdocs.workspace.domain.thread.ThreadId
import xyz.robinjoon.agentdocs.workspace.domain.thread.ThreadLocation
import java.util.UUID

class ExposedSearchCatalogTest {
    private val database = MigratedH2Database()
    private val catalog = ExposedSearchCatalog()
    private val space = database.inTransaction { insertSpace(space("docs")) }
    private val other = database.inTransaction { insertSpace(space("other")) }

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `body text matches in any case and percent or underscore match only themselves`() {
        val retry = add(document(space.id, "retry", listOf(screen("para01", "결제 Retry 100% 완료"))))
        add(document(space.id, "noise", listOf(screen("para01", "100 percent and a_b"))))

        assertThat(database.inTransaction { catalog.documents(setOf(space.id), "retry", 10, ordinary = false) }).containsExactly(retry.id)
        assertThat(database.inTransaction { catalog.documents(setOf(space.id), "100%", 10, ordinary = false) }).containsExactly(retry.id)
        assertThat(database.inTransaction { catalog.documents(setOf(space.id), "a_", 10, ordinary = false) }).hasSize(1)
        assertThat(database.inTransaction { catalog.documents(setOf(other.id), "retry", 10, ordinary = false) }).isEmpty()
    }

    @Test
    fun `trashed documents and their comments are not found, titles match on their own`() {
        val live = add(document(space.id, "live"))
        val gone = document(space.id, "gone")
        val trashed = requireNotNull(gone.trash(at))
        add(trashed)
        listOf(live, gone).forEach { target ->
            val comment = Comment.write(CommentId(UUID.randomUUID()), person, "지연 시간은?", at)
            database.inTransaction {
                insertThread(
                    CommentThread.open(ThreadId(UUID.randomUUID()), ThreadLocation(space.id, target.id, Anchor.Document, 1), comment, at),
                )
            }
        }

        assertThat(database.inTransaction { catalog.titles(setOf(space.id), "TITLE OF", 10) }).containsExactly(live.id)
        assertThat(database.inTransaction { catalog.comments(setOf(space.id), "지연", 10) }.map { it.documentId }).containsExactly(live.id)
    }

    @Test
    fun `an ordinary document is found only when asked for, and its title and comments never are`() {
        val flow = add(document(space.id, "screens", listOf(screen("page01", "결제 화면"))))
        val ordinary = database.inTransaction { insertOrdinaryDocument(space.id, "design", "결제 설계") }
        val comment = Comment.write(CommentId(UUID.randomUUID()), person, "결제 질문", at)
        val location = ThreadLocation(space.id, ordinary, Anchor.Document, 1)
        database.inTransaction {
            DocumentsTable.update({ DocumentsTable.id eq ordinary.value }) { it[updatedAt] = at.plusSeconds(60).utc() }
            insertThread(CommentThread.open(ThreadId(UUID.randomUUID()), location, comment, at))
        }

        // 일반 문서가 더 최근이어도 개수를 자르기 전에 빠진다.
        assertThat(database.inTransaction { catalog.documents(setOf(space.id), "결제", 1, ordinary = false) }).containsExactly(flow.id)
        assertThat(database.inTransaction { catalog.documents(setOf(space.id), "결제", 10, ordinary = true) })
            .containsExactly(ordinary, flow.id)
        assertThat(database.inTransaction { catalog.titles(setOf(space.id), "title of", 10) }).containsExactly(flow.id)
        assertThat(database.inTransaction { catalog.comments(setOf(space.id), "결제", 10) }).isEmpty()
    }

    private fun add(document: Document): Document = database.inTransaction { insertDocument(document) }
}

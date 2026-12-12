package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.jdbc.insert
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.agent
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.at
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.document
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.paragraph
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.person
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.revisionOf
import xyz.robinjoon.agentdocs.workspace.application.model.BlockMark
import xyz.robinjoon.agentdocs.workspace.application.model.RevisionFilter
import xyz.robinjoon.agentdocs.workspace.domain.Actor
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.SampleBlocks
import java.util.UUID

class ExposedRevisionCatalogTest {
    private val database = MigratedH2Database()
    private val revisions = ExposedRevisionCatalog()
    private val space = database.inTransaction { insertSpace(PersistenceFixtures.space("history")) }

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `history names each revision it lists and keeps the unnamed ones`() {
        val first = PersistenceFixtures.document(space.id, "two", listOf(PersistenceFixtures.paragraph("block1", "one")))
        val second =
            first.revise(
                first.header,
                listOf(PersistenceFixtures.paragraph("block1", "two")),
                PersistenceFixtures.at.plusSeconds(1),
            )
        val third =
            second.revise(
                second.header,
                listOf(PersistenceFixtures.paragraph("block1", "three")),
                PersistenceFixtures.at.plusSeconds(2),
            )
        database.inTransaction {
            insertDocument(third, revisionOf(first))
            RevisionRows.insert(revisionOf(second))
            RevisionRows.insert(revisionOf(third))
            label(first.id, 1, "Draft")
            label(first.id, 3, "Final")
        }

        val listed = database.inTransaction { revisions.list(first.id, RevisionFilter(null, null, null)) }

        assertThat(listed.map { it.number to it.name }).containsExactly(3 to "Final", 2 to null, 1 to "Draft")
        assertThat(database.inTransaction { revisions.find(first.id, 2) }?.name).isNull()
        assertThat(database.inTransaction { revisions.find(first.id, 3) }).isEqualTo(revisionOf(third).copy(name = "Final"))
    }

    @Test
    fun `pending history is hidden from both the list and individual snapshots`() {
        val first = document(space.id, "notes", SampleBlocks.all)
        val typed = first.amend(first.header, listOf(paragraph("para01", "draft")), at.plusSeconds(1))
        database.inTransaction {
            insertDocument(typed, revisionOf(first))
            RevisionRows.insert(revisionOf(typed).copy(number = 2), pending = true)
        }

        assertThat(database.inTransaction { revisions.find(first.id, 1) }).isEqualTo(revisionOf(first))
        assertThat(database.inTransaction { revisions.find(first.id, 2) }).isNull()
        assertThat(database.inTransaction { revisions.list(first.id, RevisionFilter(null, null, null)) }.map { it.number })
            .containsExactly(1)
    }

    @Test
    fun `agent revisions retain the connection on marks and resolve the human behind the latest login`() {
        val note = paragraph("para01", "updated")
        val older = document(space.id, "notes", emptyList())
        val document = older.revise(older.header, listOf(note), at.plusSeconds(5))
        database.inTransaction {
            insertDocument(document, revisionOf(older, Actor.human(UUID.randomUUID(), person.login)))
            RevisionRows.insert(revisionOf(document, agent))
            DocumentBlockMarksTable.insert {
                it[documentId] = document.id.value
                it[blockId] = note.id.value
                it[revision] = document.revision
                actor.write(it, agent)
                it[changedAt] = document.lifecycle.updatedAt.utc()
            }
        }

        assertThat(database.inTransaction { revisions.authorOf("robin") }).isEqualTo(Actor.human(person.userId, "robin"))
        assertThat(database.inTransaction { revisions.authorOf("someone") }).isNull()
        assertThat(database.inTransaction { revisions.marks(document.id) }).containsExactly(BlockMark(note.id, agent, 2, at.plusSeconds(5)))
    }

    private fun label(
        id: DocumentId,
        number: Int,
        value: String,
    ) {
        RevisionNamesTable.insert {
            it[documentId] = id.value
            it[revision] = number
            it[name] = value
        }
    }
}

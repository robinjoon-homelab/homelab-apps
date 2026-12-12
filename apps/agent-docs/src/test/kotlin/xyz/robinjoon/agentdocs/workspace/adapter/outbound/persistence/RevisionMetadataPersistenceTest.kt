package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.domain.document.ChangeSource
import xyz.robinjoon.agentdocs.workspace.domain.document.history.ChangeOrigin
import xyz.robinjoon.agentdocs.workspace.domain.document.history.CodeReference
import xyz.robinjoon.agentdocs.workspace.domain.document.history.ImportProvenance
import xyz.robinjoon.agentdocs.workspace.domain.document.history.Revision
import xyz.robinjoon.agentdocs.workspace.domain.document.history.RevisionChange

class RevisionMetadataPersistenceTest {
    private val database = MigratedH2Database()
    private val documents = ExposedDocumentRepository()
    private val space = database.inTransaction { insertSpace(PersistenceFixtures.space("history")) }

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `labels change independently while revision content origin and versions remain identical`() {
        val document = PersistenceFixtures.document(space.id, "one", listOf(PersistenceFixtures.paragraph("block1", "Text")))
        val reference = CodeReference("owner/repo", "a".repeat(40), 7)
        val provenance = ImportProvenance("obsidian", "folder/note.md")
        val origin = ChangeOrigin(PersistenceFixtures.agent, ChangeSource.MCP, listOf(reference), provenance)
        val change = RevisionChange.of(origin, "Imported", document.blocks.map { it.id }, PersistenceFixtures.at)
        val revision = Revision.of(document, change)
        database.inTransaction { documents.add(document, revision) }
        database.inTransaction { documents.nameRevision(document.id, 1, "Review") }
        val named = database.inTransaction { RevisionNamesTable.selectAll().single() }
        assertThat(named[RevisionNamesTable.documentId]).isEqualTo(document.id.value)
        assertThat(named[RevisionNamesTable.revision]).isEqualTo(1)
        assertThat(named[RevisionNamesTable.name]).isEqualTo("Review")
        val stored = database.inTransaction { storedRevisions(document.id).single() }
        assertThat(RevisionRows.revision(stored)).isEqualTo(revision)
        assertThat(database.inTransaction { documents.findById(document.id) }).isEqualTo(document)
        database.inTransaction { documents.nameRevision(document.id, 1, null) }
        assertThat(database.inTransaction { RevisionNamesTable.selectAll().count() }).isZero()
        assertThat(database.inTransaction { storedRevisions(document.id).map(RevisionRows::revision) }).containsExactly(revision)
    }
}

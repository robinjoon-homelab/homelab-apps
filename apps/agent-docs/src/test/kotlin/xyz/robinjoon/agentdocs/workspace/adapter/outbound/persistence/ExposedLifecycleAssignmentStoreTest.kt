package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.document
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.paragraph
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.revisionOf
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.space
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.lifecycle.LifecycleAssignment
import xyz.robinjoon.agentdocs.workspace.domain.lifecycle.LifecycleDefinition
import xyz.robinjoon.agentdocs.workspace.domain.lifecycle.LifecycleState
import java.util.UUID

class ExposedLifecycleAssignmentStoreTest {
    private val database = MigratedH2Database(postgresqlMode = false)
    private val assignments = ExposedLifecycleAssignmentStore()

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `moving an assignment leaves document content and revision untouched`() {
        val space = database.inTransaction { insertSpace(space("notes")) }
        val document = document(space.id, "note", listOf(paragraph("note", "본문")))
        val definition = definition(document.spaceId)
        val initial = LifecycleAssignment(definition.id, definition.startStateId, 1)
        val moved = initial.change(definition.id, definition.states.last().id)
        database.inTransaction {
            insertDocument(document)
            insertDefinition(definition)
            assignments.save(document.id, initial)
        }
        val inserted = database.inTransaction { LifecycleAssignmentsTable.selectAll().single() }
        assertThat(inserted[LifecycleAssignmentsTable.documentId]).isEqualTo(document.id.value)
        assertThat(inserted[LifecycleAssignmentsTable.definitionId]).isEqualTo(definition.id)
        assertThat(inserted[LifecycleAssignmentsTable.stateId]).isEqualTo(initial.stateId)
        assertThat(inserted[LifecycleAssignmentsTable.version]).isEqualTo(1)

        database.inTransaction { assignments.save(document.id, moved) }
        val updated = database.inTransaction { LifecycleAssignmentsTable.selectAll().single() }
        assertThat(updated[LifecycleAssignmentsTable.stateId]).isEqualTo(moved.stateId)
        assertThat(updated[LifecycleAssignmentsTable.version]).isEqualTo(2)

        assertThat(database.inTransaction { assignments.find(document.id) }).isEqualTo(moved)
        assertThat(database.inTransaction { assignments.list(definition.id, initial.stateId) }).isEmpty()
        assertThat(database.inTransaction { assignments.list(definition.id) }).isEqualTo(mapOf(document.id to moved))
        assertThat(database.inTransaction { assignments.listInSpace(definition.id, space.id) }).isEqualTo(mapOf(document.id to moved))
        val stored = database.inTransaction { DocumentsTable.selectAll().single() }
        val history = database.inTransaction { DocumentRevisionsTable.selectAll().single() }
        assertThat(DocumentRows.document(stored)).isEqualTo(document)
        assertThat(RevisionRows.revision(history)).isEqualTo(revisionOf(document))
        assertThat(history[DocumentRevisionsTable.pending]).isFalse()
    }

    @Test
    fun `the foreign key rejects a state from another definition`() {
        val space = database.inTransaction { insertSpace(space("notes")) }
        val document = document(space.id, "memo", emptyList())
        val first = definition(space.id)
        val second = definition(space.id)
        database.inTransaction {
            insertDocument(document)
            insertDefinition(first)
            insertDefinition(second)
        }
        assertThatThrownBy {
            database.inTransaction { assignments.save(document.id, LifecycleAssignment(first.id, second.startStateId, 1)) }
        }.isInstanceOf(ExposedSQLException::class.java)
        assertThat(database.inTransaction { assignments.find(document.id) }).isNull()
        assertThat(database.inTransaction { LifecycleAssignmentsTable.selectAll().count() }).isZero()
    }

    private fun definition(space: SpaceId): LifecycleDefinition {
        val first = LifecycleState(UUID.randomUUID(), "시작", "작업 시작")
        val last = LifecycleState(UUID.randomUUID(), "마무리", "작업 완료")
        return LifecycleDefinition.create(space, "작업", first.id, listOf(first, last))
    }
}

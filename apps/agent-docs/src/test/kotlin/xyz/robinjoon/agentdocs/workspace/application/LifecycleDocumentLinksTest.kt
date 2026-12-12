package xyz.robinjoon.agentdocs.workspace.application

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.context
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.head
import xyz.robinjoon.agentdocs.workspace.application.model.LifecycleAttachDraft
import xyz.robinjoon.agentdocs.workspace.application.model.LifecycleConflictException
import xyz.robinjoon.agentdocs.workspace.application.model.LifecycleMoveDraft
import xyz.robinjoon.agentdocs.workspace.application.model.LifecycleSelection
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentNotFoundException
import xyz.robinjoon.agentdocs.workspace.application.port.input.PermissionDeniedException
import xyz.robinjoon.agentdocs.workspace.application.port.output.DocumentRepository
import xyz.robinjoon.agentdocs.workspace.application.port.output.LifecycleAssignmentStore
import xyz.robinjoon.agentdocs.workspace.application.port.output.LifecycleRepository
import xyz.robinjoon.agentdocs.workspace.application.service.LifecycleAccess
import xyz.robinjoon.agentdocs.workspace.application.service.LifecycleDocumentLinks
import xyz.robinjoon.agentdocs.workspace.application.service.LifecycleWrites
import xyz.robinjoon.agentdocs.workspace.application.service.WriteJournal
import xyz.robinjoon.agentdocs.workspace.domain.Permission
import xyz.robinjoon.agentdocs.workspace.domain.lifecycle.LifecycleAssignment
import xyz.robinjoon.agentdocs.workspace.domain.lifecycle.LifecycleDefinition
import xyz.robinjoon.agentdocs.workspace.domain.lifecycle.LifecycleState
import java.util.UUID

class LifecycleDocumentLinksTest {
    private val definitions = mockk<LifecycleRepository>()
    private val assignments = mockk<LifecycleAssignmentStore>(relaxUnitFun = true)
    private val documents = mockk<DocumentRepository>()
    private val links =
        LifecycleDocumentLinks(
            definitions,
            assignments,
            documents,
            LifecycleAccess(definitions, documents, mockk()),
            LifecycleWrites(WriteJournal(mockk(), mockk(), WorkspaceFixtures.clock), mockk()),
        )
    private val space = WorkspaceFixtures.space
    private val editor = WorkspaceFixtures.agentAccess(Permission.EDIT, setOf(space.id))
    private val document = WorkspaceFixtures.document(listOf(WorkspaceFixtures.paragraph("note", "본문")), 3)
    private val states = listOf(LifecycleState(UUID.randomUUID(), "질문", "확인할 질문"), LifecycleState(UUID.randomUUID(), "검토", "검토할 자료"))
    private val definition: LifecycleDefinition = LifecycleDefinition.create(space.id, "자료 관리", states[0].id, states)
    private val first = definition.startStateId
    private val second = definition.states.last().id
    private val selection = LifecycleSelection(definition.id, definition.version)

    init {
        every { definitions.lock(definition.id) } returns definition
        every { documents.findHead(document.id) } returns head(document)
        every { documents.findByIdForUpdate(document.id) } returns document
    }

    @Test
    fun `attaching a document checks both content and assignment versions`() {
        val current = LifecycleAssignment(definition.id, first, 2)
        every { assignments.find(document.id) } returns current
        val draft = LifecycleAttachDraft(definition.id, definition.version, second, document.version, current.version)

        assertThatThrownBy { links.attach(context(editor), document.id, draft.copy(documentVersion = document.version - 1)) }
            .isInstanceOf(LifecycleConflictException::class.java)
        assertThatThrownBy { links.attach(context(editor), document.id, draft.copy(assignmentVersion = 1)) }
            .isInstanceOf(LifecycleConflictException::class.java)
        val saved = links.attach(context(editor), document.id, draft)
        assertThat(saved).isEqualTo(LifecycleAssignment(definition.id, second, 3))
    }

    @Test
    fun `moving requires the expected current state and a same state move keeps its version`() {
        val current = LifecycleAssignment(definition.id, first, 2)
        every { assignments.find(document.id) } returns current
        val draft = LifecycleMoveDraft(definition.id, definition.version, first, first, current.version)

        assertThat(links.move(context(editor), document.id, draft)).isEqualTo(current)
        assertThatThrownBy { links.move(context(editor), document.id, draft.copy(expectedStateId = second)) }
            .isInstanceOf(LifecycleConflictException::class.java)
        assertThatThrownBy { links.move(context(editor), document.id, draft.copy(version = current.version - 1)) }
            .isInstanceOf(LifecycleConflictException::class.java)
        assertThatThrownBy { links.move(context(editor), document.id, draft.copy(definitionVersion = definition.version + 1)) }
            .isInstanceOf(LifecycleConflictException::class.java)
        assertThat(links.move(context(editor), document.id, draft.copy(stateId = second)))
            .isEqualTo(LifecycleAssignment(definition.id, second, 3))
    }

    @Test
    fun `new documents use the selected definition start and reject an obsolete selection`() {
        every { assignments.find(document.id) } returns null

        assertThat(links.attachNew(context(editor), document, selection)).isEqualTo(LifecycleAssignment(definition.id, first, 1))
        assertThatThrownBy { links.attachNew(context(editor), document, selection.copy(version = 2)) }
            .isInstanceOf(LifecycleConflictException::class.java)
    }

    @Test
    fun `a global definition can start a new document in any editable space`() {
        val global = LifecycleDefinition.create(null, "공용", states.first().id, states)
        every { definitions.lock(global.id) } returns global
        every { assignments.find(document.id) } returns null

        val attached = links.attachNew(context(editor), document, LifecycleSelection(global.id, global.version))

        assertThat(attached).isEqualTo(LifecycleAssignment(global.id, global.startStateId, 1))
    }

    @Test
    fun `a reader sees the assignment but needs edit permission to move even with global delegation`() {
        val current = LifecycleAssignment(definition.id, first, 2)
        val reader = WorkspaceFixtures.agentAccess(Permission.READ, setOf(space.id)).copy(globalLibraryDelegated = true)
        val outside = WorkspaceFixtures.agentAccess(Permission.EDIT, emptySet())
        val draft = LifecycleMoveDraft(definition.id, definition.version, first, second, current.version)
        every { assignments.find(document.id) } returns current
        every { definitions.find(definition.id) } returns definition

        assertThat(links.read(reader, document.id)?.assignment).isEqualTo(current)
        assertThatThrownBy { links.move(context(reader), document.id, draft) }.isInstanceOf(PermissionDeniedException::class.java)
        assertThatThrownBy { links.read(outside, document.id) }.isInstanceOf(DocumentNotFoundException::class.java)
        assertThatThrownBy { links.move(context(outside), document.id, draft) }.isInstanceOf(DocumentNotFoundException::class.java)
    }
}

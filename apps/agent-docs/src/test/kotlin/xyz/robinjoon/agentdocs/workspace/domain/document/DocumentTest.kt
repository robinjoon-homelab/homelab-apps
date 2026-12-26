package xyz.robinjoon.agentdocs.workspace.domain.document

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.flow
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.settings
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import java.time.Instant
import java.util.UUID

class DocumentTest {
    private val id = DocumentId(UUID.fromString("7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d"))
    private val space = SpaceId(UUID.fromString("3c1d2e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f"))
    private val header = DocumentHeader(space, DocumentPath("payments/retry-design"), "Retry design", DocumentProperties.initial)
    private val createdAt = Instant.parse("2026-10-18T00:00:00Z")
    private val later = Instant.parse("2026-10-18T00:05:00Z")
    private val intro = screen("intro1", "Why we retry")
    private val detail = screen("detail", "Backoff doubles")
    private val document = Document.create(id, header, flow(intro), createdAt)

    @Test
    fun `a new document starts at revision one`() {
        assertThat(document.lifecycle).isEqualTo(DocumentLifecycle(1, createdAt, createdAt, null))
        assertThat(document.blocks).containsExactly(settings, intro)
    }

    @Test
    fun `each content change increments version and confirmation alone increments the pending revision`() {
        val revised = document.revise(header, flow(intro, detail), later)
        val amended = revised.amend(header, flow(detail), later.plusSeconds(10))

        assertThat(revised.revision).isEqualTo(2)
        assertThat(amended.revision).isEqualTo(2)
        assertThat(revised.version).isEqualTo(2)
        assertThat(amended.version).isEqualTo(3)
        val confirmed = amended.confirmRevision()
        assertThat(confirmed.revision).isEqualTo(3)
        assertThat(confirmed.version).isEqualTo(3)
        assertThat(confirmed.blocks).isEqualTo(amended.blocks)
        assertThat(amended.blocks).containsExactly(settings, detail)
        assertThat(amended.lifecycle.updatedAt).isEqualTo(later.plusSeconds(10))
    }

    @Test
    fun `a revision never moves the document to another space`() {
        val elsewhere = header.copy(spaceId = SpaceId(UUID.fromString("00000000-0000-4000-8000-000000000001")))

        assertThatThrownBy { document.revise(elsewhere, flow(intro), later) }
            .isInstanceOf(InvalidDocumentException::class.java)
            .hasMessage("a revision cannot move the document to another space")
    }

    @Test
    fun `block ids must be unique because comments and edits address blocks by id`() {
        val copy = screen("other1", "Same id").withId(intro.id)

        assertThatThrownBy { Document.create(id, header, flow(intro, copy), createdAt) }
            .isInstanceOf(InvalidDocumentException::class.java)
            .hasMessage("block ids must be unique: intro1")
    }

    @Test
    fun `only a screen flow can be a document that changes`() {
        assertThatThrownBy { Document.create(id, header.copy(type = DocumentHeader.ORDINARY), flow(intro), createdAt) }
            .isInstanceOf(InvalidDocumentException::class.java)
        assertThatThrownBy { header.copy(type = "sheet") }.isInstanceOf(InvalidDocumentException::class.java)
    }

    @Test
    fun `trashing and untrashing are new revisions and repeating them changes nothing`() {
        val trashed = requireNotNull(document.trash(later))
        val untrashed = requireNotNull(trashed.untrash(later.plusSeconds(1)))

        assertThat(trashed.isTrashed).isTrue()
        assertThat(trashed.revision).isEqualTo(2)
        assertThat(trashed.trash(later)).isNull()
        assertThat(untrashed.isTrashed).isFalse()
        assertThat(untrashed.revision).isEqualTo(3)
        assertThat(untrashed.untrash(later)).isNull()
    }

    @Test
    fun `later changes to the caller's list do not reach the document`() {
        val source = mutableListOf<Block>(settings, intro)
        val created = Document.create(id, header, source, createdAt)

        source += detail

        assertThat(created.blocks).containsExactly(settings, intro)
        assertThat(created.blocks).isUnmodifiable()
    }
}

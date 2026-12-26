package xyz.robinjoon.agentdocs.workspace.application

import com.knuddels.jtokkit.Encodings
import com.knuddels.jtokkit.api.EncodingType
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.tokenization.O200kMarkdownTokenCounter
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.agentAccess
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.document
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.documentId
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.flow
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.head
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.now
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.owner
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.ownerAccess
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.revision
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.space
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.spaceId
import xyz.robinjoon.agentdocs.workspace.application.model.FlowQuery
import xyz.robinjoon.agentdocs.workspace.application.model.InvalidRequestException
import xyz.robinjoon.agentdocs.workspace.application.model.MarkdownFormat
import xyz.robinjoon.agentdocs.workspace.application.model.MarkdownRequest
import xyz.robinjoon.agentdocs.workspace.application.model.OrdinaryDocument
import xyz.robinjoon.agentdocs.workspace.application.model.RevisionFilter
import xyz.robinjoon.agentdocs.workspace.application.model.RevisionSummary
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentNotFoundException
import xyz.robinjoon.agentdocs.workspace.application.port.output.DocumentRepository
import xyz.robinjoon.agentdocs.workspace.application.port.output.OrdinaryDocumentCatalog
import xyz.robinjoon.agentdocs.workspace.application.port.output.RevisionCatalog
import xyz.robinjoon.agentdocs.workspace.application.port.output.SpaceRepository
import xyz.robinjoon.agentdocs.workspace.application.port.output.ThreadRepository
import xyz.robinjoon.agentdocs.workspace.application.service.DocumentQueryService
import xyz.robinjoon.agentdocs.workspace.application.service.MarkdownPages
import xyz.robinjoon.agentdocs.workspace.domain.Permission
import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.ChangeSource
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.history.BlockChangeKind
import xyz.robinjoon.agentdocs.workspace.domain.document.history.ChangeOrigin
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.DocumentMarkdown
import xyz.robinjoon.agentdocs.workspace.domain.thread.ThreadId
import java.util.UUID

class DocumentQueryServiceTest {
    private val documents = mockk<DocumentRepository>()
    private val revisions = mockk<RevisionCatalog>()
    private val spaces = mockk<SpaceRepository>()
    private val threads = mockk<ThreadRepository>()
    private val ordinary = mockk<OrdinaryDocumentCatalog>()
    private val service = DocumentQueryService(documents, revisions, spaces, threads, ordinary, MarkdownPages(O200kMarkdownTokenCounter()))
    private val intro = FlowDesignBlock.parse(BlockId("intro1"), """{"kind":"screen","id":"home","code":"M-01","name":"Intro"}""")
    private val details = FlowDesignBlock.parse(BlockId("state1"), """{"kind":"state","id":"open","screen":"home","name":"Details"}""")
    private val next = screen("next01", "Next")
    private val blocks = listOf(intro, next, details)

    @Test
    fun `a section is the screen with the blocks that belong to it`() {
        every { documents.findById(documentId) } returns document(blocks, revision = 2)
        every { spaces.findById(spaceId) } returns space

        val chunk = service.markdown(ownerAccess, documentId, MarkdownRequest(MarkdownFormat.PLAIN, intro.id, null, 0))

        assertThat(chunk.text).endsWith("---\n\n" + BlockMarkdown.write(listOf(intro, details), annotated = false) + "\n")
        assertThat(chunk.text).startsWith("---\nid: $documentId\nspace: agent-docs\n")
        assertThat(chunk.text).contains("version: 2\n")
        assertThat(chunk.nextCursor).isNull()
    }

    @Test
    fun `one oversized block yields canonical bytes across token bounded pages`() {
        val wordy = screen("long01", "Long").let { it.withFields(it.fields + ("description" to "漢字🙂\n".repeat(15_000))) }
        val long = document(listOf(intro, wordy, next), revision = 2)
        every { documents.findById(documentId) } returns long
        every { spaces.findById(spaceId) } returns space
        val encoding = Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.O200K_BASE)
        val request = MarkdownRequest(MarkdownFormat.ANNOTATED, null, null, 0)
        val pages =
            generateSequence(service.markdown(ownerAccess, documentId, request)) { page ->
                page.nextCursor?.let { service.markdown(ownerAccess, documentId, request.copy(cursor = it)) }
            }.toList()

        assertThat(pages).hasSizeGreaterThan(1)
        assertThat(pages).allSatisfy { assertThat(encoding.countTokensOrdinary(it.text)).isLessThanOrEqualTo(20_000) }
        assertThat(
            pages.joinToString("") { it.text },
        ).isEqualTo(DocumentMarkdown.parts(long, space.slug, true, long.blocks).joinToString(""))
        val outline = service.markdown(ownerAccess, documentId, request.copy(format = MarkdownFormat.OUTLINE))
        assertThat(outline.text).contains("b:long01", "b:next01")
        assertThat(outline.nextCursor).isNull()
    }

    @Test
    fun `a historical markdown read uses stored contents and the current slug`() {
        every { documents.findById(documentId) } returns document(blocks, revision = 3)
        every { spaces.findById(spaceId) } returns space
        every { revisions.find(documentId, 1) } returns
            revision(
                1,
                flow(screen("para01", "historical")),
                ChangeOrigin(owner, ChangeSource.WEB),
                now,
            )

        val historical = service.markdown(ownerAccess, documentId, MarkdownRequest(MarkdownFormat.PLAIN, null, null, 0, 1))

        assertThat(
            historical.text,
        ).contains("space: agent-docs\n", "version: 1\n").contains("\"name\":\"historical\"").doesNotContain("Intro")
        assertThat(historical.document.revision).isEqualTo(1)
    }

    @Test
    fun `asking for a block the document does not have explains how to find ids`() {
        every { documents.findById(documentId) } returns document(blocks, revision = 2)
        every { spaces.findById(spaceId) } returns space

        assertThatThrownBy {
            service.markdown(
                ownerAccess,
                documentId,
                MarkdownRequest(MarkdownFormat.PLAIN, null, listOf(BlockId("gone99")), 0),
            )
        }.isInstanceOfSatisfying(
            InvalidRequestException::class.java,
        ) { assertThat(it.fix).isEqualTo("read the outline to find block ids") }
    }

    @Test
    fun `opening a document returns its space and content for people and agents`() {
        every { documents.findById(documentId) } returns document(blocks, revision = 2)
        every { spaces.findById(spaceId) } returns space
        every { revisions.marks(documentId) } returns emptyList()

        val byPerson = service.open(ownerAccess, documentId)
        val byAgent = service.open(agentAccess(Permission.READ, setOf(spaceId)), documentId)

        assertThat(byPerson.space).isEqualTo(space)
        assertThat(byAgent.document.revision).isEqualTo(2)
    }

    @Test
    fun `a diff to the current revision lists block changes and a unified diff naming each block`() {
        val old = screen("para01", "old")
        val gone = screen("para02", "gone")
        val new = screen("para01", "new")
        val added = screen("para03", "added")
        every { documents.findById(documentId) } returns
            document(listOf(new, added), revision = 3)
        every { revisions.find(documentId, 1) } returns
            revision(1, flow(old, gone), ChangeOrigin(owner, ChangeSource.WEB), now)

        val diff = service.diff(ownerAccess, documentId, 1, null)

        assertThat(diff.changes.map { it.blockId.value to it.kind }).containsExactly(
            "para01" to BlockChangeKind.MODIFIED,
            "para02" to BlockChangeKind.REMOVED,
            "para03" to BlockChangeKind.ADDED,
        )
        assertThat(diff.unified).isEqualTo(
            "--- rev 1\n+++ rev 3\n" +
                "@@ -5,7 +5,7 @@ b:para01 b:para02 b:para03\n" +
                lines("-", old) + "-\n" + lines("-", gone) + lines("+", new) + "+\n" + lines("+", added),
        )
    }

    @Test
    fun `history lists revisions with the threads they answered`() {
        val thread = ThreadId(UUID.randomUUID())
        every { documents.findHead(documentId) } returns head(document(blocks, revision = 2))
        every { threads.linksByRevision(documentId) } returns mapOf(2 to listOf(thread))
        every { revisions.list(documentId, RevisionFilter(null, null, null)) } returns
            listOf(
                2,
                1,
            ).map { RevisionSummary(it, "Retry design", revision(it, blocks, ChangeOrigin(owner, ChangeSource.WEB), now).change) }

        val entries = service.revisions(ownerAccess, documentId, RevisionFilter(null, null, null))

        assertThat(entries.map { it.revision.number to it.threads }).containsExactly(2 to listOf(thread), 1 to emptyList())
    }

    @Test
    fun `a document in a space the caller cannot see is not found`() {
        every { documents.findHead(documentId) } returns head(document(blocks, revision = 2))

        assertThatThrownBy {
            service.revision(agentAccess(Permission.READ, emptySet()), documentId, 1)
        }.isInstanceOf(DocumentNotFoundException::class.java)
    }

    @Test
    fun `an ordinary document is read only when asked for, from its stored latest markdown`() {
        val body = "<!-- b:para01 h:11111111 -->\n본문 하나\n\n<!-- b:para02 h:22222222 -->\n본문 둘"
        val flow = head(document(blocks, revision = 2))
        val stored = OrdinaryDocument(flow.copy(header = flow.header.copy(type = "doc")), body, "")
        every { documents.findById(documentId) } returns null
        every { ordinary.find(documentId) } returns stored
        every { spaces.findById(spaceId) } returns space
        val request = MarkdownRequest(MarkdownFormat.ANNOTATED, null, null, 0)

        val annotated = service.markdownOfAny(ownerAccess, documentId, request)
        val plain = service.markdownOfAny(ownerAccess, documentId, request.copy(format = MarkdownFormat.PLAIN))

        assertThat(
            annotated.text,
        ).startsWith("---\nid: $documentId\nspace: agent-docs\n").contains("type: doc\n").endsWith("---\n\n$body\n")
        assertThat(annotated.document).isEqualTo(stored.head)
        assertThat(annotated.totalBlocks).isEqualTo(2)
        assertThat(plain.text).endsWith("---\n\n본문 하나\n\n본문 둘\n")
        assertThatThrownBy { service.markdown(ownerAccess, documentId, request) }
            .isInstanceOf(DocumentNotFoundException::class.java)
        assertThatThrownBy { service.markdownOfAny(agentAccess(Permission.READ, emptySet()), documentId, request) }
            .isInstanceOf(DocumentNotFoundException::class.java)
    }

    @Test
    fun `a long ordinary document continues from the cursor and joins back to the same text`() {
        val body = "<!-- b:para01 h:11111111 -->\n" + "긴 본문 🙂 ".repeat(20_000)
        val flow = head(document(blocks, revision = 2))
        every { documents.findById(documentId) } returns null
        every { ordinary.find(documentId) } returns OrdinaryDocument(flow.copy(header = flow.header.copy(type = "doc")), body, "")
        every { spaces.findById(spaceId) } returns space
        val request = MarkdownRequest(MarkdownFormat.ANNOTATED, null, null, 0)

        val pages =
            generateSequence(service.markdownOfAny(ownerAccess, documentId, request)) { page ->
                page.nextCursor?.let { service.markdownOfAny(ownerAccess, documentId, request.copy(cursor = it)) }
            }.toList()

        assertThat(pages).hasSizeGreaterThan(1)
        assertThat(pages.joinToString("") { it.text }).endsWith("---\n\n$body\n")
    }

    @Test
    fun `an ordinary document refuses earlier revisions and reading by block`() {
        val flow = head(document(blocks, revision = 2))
        every { documents.findById(documentId) } returns null
        every { ordinary.find(documentId) } returns OrdinaryDocument(flow.copy(header = flow.header.copy(type = "doc")), "본문", "")
        every { spaces.findById(spaceId) } returns space
        val request = MarkdownRequest(MarkdownFormat.PLAIN, null, null, 0)

        assertThatThrownBy { service.markdownOfAny(ownerAccess, documentId, request.copy(revision = 1)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("only the latest content of an ordinary document can be read")
        listOf(
            request.copy(format = MarkdownFormat.OUTLINE),
            request.copy(section = intro.id),
            request.copy(blocks = listOf(intro.id)),
            request.copy(format = MarkdownFormat.OUTLINE, flowQuery = FlowQuery(text = "본문")),
        ).forEach {
            assertThatThrownBy { service.markdownOfAny(ownerAccess, documentId, it) }
                .isInstanceOf(InvalidRequestException::class.java)
                .hasMessage("an ordinary document is read from start to end")
        }
    }

    private fun lines(
        prefix: String,
        block: Block,
    ): String = BlockMarkdown.of(block).lines().joinToString("") { "$prefix$it\n" }
}

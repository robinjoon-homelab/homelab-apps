package xyz.robinjoon.agentdocs.workspace.domain.document.edit

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.flow
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown

class DocumentEditorTest {
    private val first = screen("first1", "First")
    private val second = screen("second", "Second has a typo: teh")
    private val third = screen("third1", "Third")
    private val blocks = flow(first, second, third)

    @Test
    fun `a replacement keeps the target's place and id while an insert avoids ids the document already uses`() {
        val rewritten = second.withFields(second.fields + ("name" to "Rewritten")).withId(BlockId("zzzz"))
        val added = screen("fourth", "Added").withId(first.id)
        val operations =
            listOf(
                EditOperation.Replace(second.id, hash(second), listOf(rewritten)),
                EditOperation.Insert(BlockPosition.After(second.id), listOf(added)),
            )

        val edited = DocumentEditor.apply(blocks, operations).drop(1)

        assertThat(edited.map(::text)).containsExactly("First", "Rewritten", "Added", "Third")
        assertThat(edited[1].id).isEqualTo(second.id)
        assertThat(edited.map { it.id }.toSet()).hasSize(4)
        assertThatThrownBy {
            DocumentEditor.apply(
                blocks,
                listOf(EditOperation.Replace(second.id, hash(second), listOf(rewritten, added))),
            )
        }.isInstanceOf(InvalidEditException::class.java)
    }

    @Test
    fun `every block changed since it was read is reported and nothing is applied`() {
        val operations =
            listOf(
                EditOperation.Insert(BlockPosition.Start, listOf(screen("newone", "New"))),
                EditOperation.Delete(first.id, "00000000"),
                EditOperation.Move(third.id, "11111111", BlockPosition.Start),
                EditOperation.Delete(BlockId("gone01"), "22222222"),
            )

        assertThatThrownBy { DocumentEditor.apply(blocks, operations) }
            .isInstanceOfSatisfying(EditConflictException::class.java) { conflict ->
                assertThat(conflict.conflicts).containsExactly(
                    BlockConflict(first.id, hash(first), BlockMarkdown.of(first), first),
                    BlockConflict(third.id, hash(third), BlockMarkdown.of(third), third),
                    BlockConflict(BlockId("gone01"), null, null),
                )
            }
    }

    @Test
    fun `inserts, moves, and deletes apply in order`() {
        val operations =
            listOf(
                EditOperation.Insert(BlockPosition.After(first.id), listOf(screen("insert", "Inserted"))),
                EditOperation.Move(third.id, hash(third), BlockPosition.Start),
                EditOperation.Delete(second.id, hash(second)),
                EditOperation.Insert(BlockPosition.End, listOf(screen("ending", "End"))),
            )

        assertThat(DocumentEditor.apply(blocks, operations).drop(1).map(::text)).containsExactly("Third", "First", "Inserted", "End")
    }

    @Test
    fun `a text replacement changes exactly one occurrence inside the block`() {
        val edited = DocumentEditor.apply(blocks, listOf(EditOperation.ReplaceText(second.id, hash(second), "teh", "the")))

        assertThat(edited).isEqualTo(flow(first, screen("second", "Second has a typo: the"), third))
    }

    @Test
    fun `replaceText conflicts on any change to the block even when the find text is still present`() {
        val changed = screen("second", "A new prefix. Second has a typo: teh")
        val operation = EditOperation.ReplaceText(second.id, hash(second), "teh", "the")

        assertThatThrownBy { DocumentEditor.apply(flow(changed), listOf(operation)) }
            .isInstanceOfSatisfying(EditConflictException::class.java) {
                assertThat(it.conflicts).containsExactly(BlockConflict(second.id, hash(changed), BlockMarkdown.of(changed), changed))
            }
    }

    @Test
    fun `text that is gone answers with the block as it is now, and text found twice is rejected`() {
        assertThatThrownBy { DocumentEditor.apply(blocks, listOf(EditOperation.ReplaceText(second.id, hash(second), "missing", "x"))) }
            .isInstanceOfSatisfying(EditConflictException::class.java) {
                assertThat(
                    it.conflicts,
                ).containsExactly(BlockConflict(second.id, BlockMarkdown.hash(second), BlockMarkdown.of(second), second))
            }
        assertThatThrownBy { DocumentEditor.apply(blocks, listOf(EditOperation.ReplaceText(second.id, hash(second), "second", "x"))) }
            .isInstanceOf(InvalidEditException::class.java)
            .hasMessage("operation 0: find text must occur exactly once in block second, found 2")
    }

    @Test
    fun `an operation on a block an earlier operation removed names the operation`() {
        val operations =
            listOf(EditOperation.Delete(second.id, hash(second)), EditOperation.ReplaceText(second.id, hash(second), "teh", "the"))

        assertThatThrownBy { DocumentEditor.apply(blocks, operations) }
            .isInstanceOf(InvalidEditException::class.java)
            .hasMessage("operation 1: block second not found")
    }

    private fun hash(block: Block): String = BlockMarkdown.hash(block)

    private fun text(block: Block): String = block.plainText()
}

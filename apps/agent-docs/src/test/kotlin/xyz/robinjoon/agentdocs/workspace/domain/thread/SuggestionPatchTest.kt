package xyz.robinjoon.agentdocs.workspace.domain.thread

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowRules
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowScreen
import xyz.robinjoon.agentdocs.workspace.domain.document.edit.EditConflictException
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown

class SuggestionPatchTest {
    @Test
    fun `changing an annotation description preserves drawing identity and requires its viewed state`() {
        val annotation = FlowDesignBlock.parse(BlockId("annot1"), """{"kind":"annotation","id":"a","screen":"s","description":"old"}""")
        val state = FlowDesignBlock.parse(BlockId("state1"), """{"kind":"state","id":"on","screen":"s"}""")
        val basis = SuggestionBasis(Anchor.Whole(annotation.id, "", state.id), BlockMarkdown.hash(annotation), "old", "new")
        val changed = SuggestionPatch.apply(listOf(annotation, state), basis).filterIsInstance<FlowDesignBlock>()
        assertThat(changed.first()).isEqualTo(annotation.withFields(annotation.fields + ("description" to "new")))
        assertThat(changed.last()).isEqualTo(state)
        assertThatThrownBy { SuggestionPatch.apply(listOf(annotation), basis) }.isInstanceOf(EditConflictException::class.java)
    }

    @Test
    fun `a legacy screen or element suggestion replaces its whole description and keeps other blocks`() {
        val (settings, first) = FlowRules.initial("phone", "M")
        val screen = (first as FlowScreen).copy(desc = "old")
        val basis = SuggestionBasis(Anchor.Whole(screen.id, "old"), BlockMarkdown.hash(screen), "old", "new")

        assertThat(SuggestionPatch.apply(listOf(settings, screen), basis)).containsExactly(settings, screen.copy(desc = "new"))
        assertThatThrownBy { SuggestionPatch.apply(listOf(settings, screen), basis.copy(before = "other")) }
            .isInstanceOf(EditConflictException::class.java)
    }

    @Test
    fun `a suggestion on part of a block's text cannot be applied`() {
        val screen = FlowScreen(BlockId("screen1"), "M-01", "hello world")
        val basis = SuggestionBasis(Anchor.Text(screen.id, 6, 11, "world"), BlockMarkdown.hash(screen), "world", "friend")

        assertThatThrownBy { SuggestionPatch.apply(listOf(screen), basis) }.isInstanceOf(EditConflictException::class.java)
    }

    @Test
    fun `a stale hash stops the complete suggestion`() {
        val block = screen("intro1", "hello").let { it.withFields(it.fields + ("description" to "old")) }
        val basis = SuggestionBasis(Anchor.Whole(block.id, block.plainText()), "stale", "old", "new")
        assertThatThrownBy { SuggestionPatch.apply(listOf(block), basis) }.isInstanceOf(EditConflictException::class.java)
    }
}

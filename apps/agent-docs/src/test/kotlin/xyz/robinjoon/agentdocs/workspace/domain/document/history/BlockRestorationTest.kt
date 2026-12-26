package xyz.robinjoon.agentdocs.workspace.domain.document.history

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.flow
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.settings
import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException

class BlockRestorationTest {
    private val first = screen("first1", "First")
    private val middle = screen("middle", "Original")
    private val last = screen("last01", "Last")

    @Test
    fun `an existing block keeps its current position while other content stays intact`() {
        val changed = screen("middle", "Changed")
        val current = flow(last, changed, first)
        assertThat(BlockRestoration.restore(current, flow(first, middle, last), middle.id)).containsExactly(settings, last, middle, first)
    }

    @Test
    fun `a deleted block follows the nearest surviving predecessor before trying a successor`() {
        val earlier = flow(first, screen("gone01", "gone"), middle, last)
        assertThat(BlockRestoration.restore(flow(last, first), earlier, middle.id)).containsExactly(settings, last, first, middle)
        assertThat(BlockRestoration.restore(flow(last), earlier, middle.id)).containsExactly(settings, middle, last)
    }

    @Test
    fun `missing historical blocks and duplicate original ids fail explicitly`() {
        assertThatThrownBy {
            BlockRestoration.restore(
                flow(first),
                flow(last),
                middle.id,
            )
        }.isInstanceOf(InvalidDocumentException::class.java)
        assertThatThrownBy {
            BlockRestoration.restore(flow(first), flow(middle, middle), middle.id)
        }.isInstanceOf(InvalidDocumentException::class.java)
    }
}

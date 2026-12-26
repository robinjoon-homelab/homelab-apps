package xyz.robinjoon.agentdocs.workspace.application

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.model.AnchorRequest
import xyz.robinjoon.agentdocs.workspace.application.model.InvalidRequestException
import xyz.robinjoon.agentdocs.workspace.application.service.AnchorPlacement
import xyz.robinjoon.agentdocs.workspace.domain.thread.Anchor

class AnchorPlacementTest {
    private val screen = WorkspaceFixtures.screen("screen1", "배포 흐름 ".repeat(50).trim())
    private val document = WorkspaceFixtures.document(listOf(screen), 1)

    @Test
    fun `a comment on a design anchors to the whole block and quotes the start of its text`() {
        val anchor = AnchorPlacement.place(AnchorRequest.Whole(screen.id), document)

        assertThat(anchor).isEqualTo(Anchor.Whole(screen.id, screen.plainText().take(200)))
    }

    @Test
    fun `a design has no text range to anchor to, even when the quote is in its text`() {
        assertThatThrownBy { AnchorPlacement.place(AnchorRequest.Text(screen.id, "배포", 0), document) }
            .isInstanceOf(InvalidRequestException::class.java)
    }
}

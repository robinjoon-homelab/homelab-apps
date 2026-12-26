package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.flow
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentProperties
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentStatus

class DocumentMarkdownTest {
    @Test
    fun `front matter exposes the content version while pending edits keep the confirmed revision`() {
        val initial = WorkspaceFixtures.document(listOf(screen("para01", "Before")), revision = 3)
        val properties = DocumentProperties.of(listOf("payments", "retry"), DocumentStatus.IN_REVIEW, "robin")
        val header = initial.header.copy(title = "Retry \"design\"", properties = properties)
        val typed = initial.amend(header, flow(screen("para01", "After")), WorkspaceFixtures.now)

        val markdown = DocumentMarkdown.parts(typed, WorkspaceFixtures.space.slug, annotated = true, typed.blocks).joinToString("")

        val head =
            """
            ---
            id: ${typed.id}
            space: agent-docs
            path: payments/retry
            title: "Retry \"design\""
            type: flow
            status: in_review
            tags: [payments, retry]
            assignee: robin
            version: 4
            ---
            """.trimIndent()
        assertThat(typed.revision).isEqualTo(3)
        assertThat(markdown).isEqualTo(head + "\n\n" + BlockMarkdown.write(typed.blocks, annotated = true) + "\n")
    }
}

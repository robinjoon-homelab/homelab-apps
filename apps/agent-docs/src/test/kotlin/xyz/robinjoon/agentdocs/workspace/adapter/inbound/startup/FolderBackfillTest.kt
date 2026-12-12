package xyz.robinjoon.agentdocs.workspace.adapter.inbound.startup

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.DefaultApplicationArguments
import xyz.robinjoon.agentdocs.support.CapturedLogs
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.document
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.ownerAccess
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentUseCase
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentPath
import xyz.robinjoon.agentdocs.workspace.domain.document.PathTakenException
import java.util.UUID

class FolderBackfillTest {
    @Test
    fun `a path conflict allows startup and warns of a retry without revealing the folder`() {
        val path = DocumentPath("private-${UUID.randomUUID()}")
        val documents = mockk<DocumentUseCase>()
        every { documents.fillMissingParents(ownerAccess) } throws PathTakenException(path) andThen listOf(document(emptyList(), 1))
        val runner = FolderBackfill(documents) { ownerAccess }

        val startup = CapturedLogs.during { runner.run(DefaultApplicationArguments()) }
        val retry = CapturedLogs.during { runner.backfill() }

        assertThat(startup.fullText() + retry.fullText()).doesNotContain(path.value)
        assertThat(startup.warningsFrom(FolderBackfill::class.java)).anySatisfy { assertThat(it).contains("PathTakenException", "retry") }
        assertThat(retry.fullText()).contains("Turned 1 folders into documents")
    }
}

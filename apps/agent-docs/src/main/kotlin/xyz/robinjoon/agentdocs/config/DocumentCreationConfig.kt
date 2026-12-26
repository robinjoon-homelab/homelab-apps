package xyz.robinjoon.agentdocs.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentCreationUseCase
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentUseCase
import xyz.robinjoon.agentdocs.workspace.application.service.DocumentCreationService
import xyz.robinjoon.agentdocs.workspace.application.service.WriteJournal

@Configuration(proxyBeanMethods = false)
class DocumentCreationConfig {
    @Bean
    fun documentCreation(
        documents: DocumentUseCase,
        workspace: WorkspacePersistence,
        journal: WriteJournal,
    ): DocumentCreationUseCase = DocumentCreationService(documents, workspace.spaces, workspace.documents, journal)
}

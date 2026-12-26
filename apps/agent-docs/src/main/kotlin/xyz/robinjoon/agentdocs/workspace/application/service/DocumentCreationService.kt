package xyz.robinjoon.agentdocs.workspace.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentCreationDraft
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentDraft
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentWrite
import xyz.robinjoon.agentdocs.workspace.application.model.InvalidRequestException
import xyz.robinjoon.agentdocs.workspace.application.model.OperationRecord
import xyz.robinjoon.agentdocs.workspace.application.model.WriteContext
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentCreationUseCase
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentUseCase
import xyz.robinjoon.agentdocs.workspace.application.port.input.SpaceNotFoundException
import xyz.robinjoon.agentdocs.workspace.application.port.output.DocumentRepository
import xyz.robinjoon.agentdocs.workspace.application.port.output.SpaceRepository
import xyz.robinjoon.agentdocs.workspace.domain.Permission
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentPath
import xyz.robinjoon.agentdocs.workspace.domain.space.SpaceSlug

@Transactional(readOnly = true)
class DocumentCreationService(
    private val documents: DocumentUseCase,
    private val spaces: SpaceRepository,
    private val repository: DocumentRepository,
    private val journal: WriteJournal,
) : DocumentCreationUseCase {
    private val replay = DocumentReplay(repository)

    @Transactional
    override fun create(
        context: WriteContext,
        space: SpaceSlug,
        draft: DocumentCreationDraft,
    ): DocumentWrite {
        journal.replayed(context, CREATE)?.let { return replay.result(context.access, it) }
        val target = spaces.findBySlugForUpdate(space)?.takeIf { context.access.sees(it.id) } ?: throw SpaceNotFoundException(space)
        Permissions.require(context.access, target.id, Permission.EDIT, "writing documents")
        val written = documents.create(context.copy(operationId = null), space, prepare(target.id, draft))
        journal.remember(context, OperationRecord(CREATE, written.document.id.value, written.revision, documentWrite = written))
        return written
    }

    private fun prepare(
        space: SpaceId,
        draft: DocumentCreationDraft,
    ): DocumentDraft {
        val title =
            draft.placement.title
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?: "제목 없는 문서"
        val path = draft.placement.path ?: nextPath(space, draft.placement.parent, title)
        return DocumentDraft(path, title, draft.properties, draft.blocks)
    }

    private fun nextPath(
        space: SpaceId,
        parent: DocumentPath?,
        title: String,
    ): DocumentPath {
        val prefix = parent?.let { "${it.value}/" }.orEmpty()
        val length = minOf(80, DocumentPath.MAX_LENGTH - prefix.length)
        if (length <= 0) throw InvalidRequestException("the parent path leaves no room for a child")
        val name = slugSeparator.replace(title, "-").trim('-', '.').ifEmpty { "document" }
        return generateSequence(1, Int::inc).firstNotNullOf { index ->
            val suffix = if (index == 1) "" else "-$index"
            if (suffix.length >= length) throw InvalidRequestException("the parent path leaves no room for a unique child path")
            val path = DocumentPath(prefix + name.take(length - suffix.length) + suffix)
            path.takeIf { repository.liveIdsAt(space, listOf(it)).isEmpty() }
        }
    }

    private companion object {
        const val CREATE = "document.createConfigured"
        val slugSeparator = Regex("[^\\p{L}\\p{N}._-]+")
    }
}

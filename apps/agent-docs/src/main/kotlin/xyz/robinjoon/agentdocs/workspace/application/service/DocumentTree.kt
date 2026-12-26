package xyz.robinjoon.agentdocs.workspace.application.service

import xyz.robinjoon.agentdocs.application.model.ActivitySubject
import xyz.robinjoon.agentdocs.workspace.application.model.InvalidRequestException
import xyz.robinjoon.agentdocs.workspace.application.model.RelatedChange
import xyz.robinjoon.agentdocs.workspace.application.model.RelatedWrite
import xyz.robinjoon.agentdocs.workspace.application.model.WriteContext
import xyz.robinjoon.agentdocs.workspace.application.port.output.DocumentRepository
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentPath
import xyz.robinjoon.agentdocs.workspace.domain.document.PathTakenException
import xyz.robinjoon.agentdocs.workspace.domain.document.history.ChangeOrigin
import xyz.robinjoon.agentdocs.workspace.domain.document.history.Revision
import xyz.robinjoon.agentdocs.workspace.domain.document.history.RevisionChange
import xyz.robinjoon.agentdocs.workspace.domain.document.history.RevisionKind
import java.time.Instant

// 경로의 앞부분이 같은 문서를 함께 옮긴다. 이동·휴지통 이동·복원·삭제하는 쓰기는 그 아래 화면 흐름 문서를 함께 바꾼다.
// 경로의 앞부분에 문서가 없어도 되므로 빈 상위 문서는 만들지 않는다. 문서는 저마다 루트지만 여기서 쓰는 문서는 요청이
// 가리킨 문서와 함께 커밋되거나 롤백된다.
internal class DocumentTree(
    private val documents: DocumentRepository,
    private val journal: WriteJournal,
) {
    // 휴지통에서 돌아오는 문서에 쓴다. 비어 있는 상위 경로의 문서가 휴지통에 있으면 함께 돌아온다.
    fun reviveParents(
        context: WriteContext,
        space: SpaceId,
        path: DocumentPath,
        at: Instant,
    ): List<RelatedWrite> {
        val ancestors = path.ancestors
        if (ancestors.isEmpty()) return emptyList()
        val held = documents.liveIdsAt(space, ancestors)
        return ancestors.filter { it !in held }.mapNotNull { ancestor ->
            documents.lockLastTrashedAt(space, ancestor)?.let {
                RelatedWrite(transition(context, it, Along.PARENT_RESTORED, at), RelatedChange.RESTORED)
            }
        }
    }

    // 옮기는 문서 아래의 각 문서가 갈 경로를 쓰기 전에 정한다. 도착 경로 하나라도 경로 한도를 넘거나 다른 문서가
    // 쓰고 있으면 이동 전체를 거절한다.
    fun planMove(
        document: Document,
        to: DocumentPath,
    ): List<Pair<Document, DocumentPath>> {
        // 휴지통에 든 문서의 예전 경로 아래 있는 휴지통 밖 문서는 그 뒤 그 경로를 차지한 문서에 딸린다.
        if (document.isTrashed) throw InvalidRequestException("a document in the trash cannot move", "restore it first")
        val from = document.header.path
        if (to.isWithin(from)) throw InvalidRequestException("$from cannot move under itself", "pick a path outside it")
        val moves = documents.lockLiveUnder(document.spaceId, from).map { it to it.header.path.movedFrom(from, to) }
        requireFree(document.spaceId, listOf(to) + moves.map { it.second }, moves.map { it.first.id }.toSet() + document.id)
        return moves
    }

    fun planTransfer(
        document: Document,
        space: SpaceId,
        to: DocumentPath,
    ): List<Pair<Document, DocumentPath>> {
        if (document.isTrashed) throw InvalidRequestException("a document in the trash cannot move", "restore it first")
        if (space == document.spaceId && to.isWithin(document.header.path) && to != document.header.path) {
            throw InvalidRequestException("a document cannot move under itself", "pick a path outside it")
        }
        val moves =
            documents
                .lockLiveUnder(
                    document.spaceId,
                    document.header.path,
                ).map {
                    it to
                        it.header.path.movedFrom(
                            document.header.path,
                            to,
                        )
                }
        val all = listOf(document to to) + moves
        requireFree(space, all.map { it.second }, all.map { it.first.id }.toSet())
        return all
    }

    fun moveAlong(
        context: WriteContext,
        moves: List<Pair<Document, DocumentPath>>,
    ): List<RelatedWrite> =
        moves.map { (document, target) ->
            val now = journal.now()
            val revised =
                PendingEdits(
                    documents,
                    journal,
                ).confirm(document).revise(
                    document.header.copy(path = target),
                    document.blocks,
                    now,
                )
            val change = RevisionChange.of(originOf(context), MOVED_ALONG, emptyList(), now)
            val saved = documents.update(revised, Revision.of(revised, change), amended = false)
            journal.confirmed(saved, change)
            journal.record(context, "document.revised", subjectOf(saved), "${saved.header.title}: $MOVED_ALONG")
            RelatedWrite(saved, RelatedChange.MOVED)
        }

    // 휴지통에 넣는 문서 아래의 휴지통 밖 문서는 모두 같은 시각으로 휴지통에 들어간다. 나중에 복원할 때 이 시각으로
    // 함께 들어간 문서와 따로 들어간 문서를 가른다.
    fun trashAlong(
        context: WriteContext,
        document: Document,
        at: Instant,
    ): List<RelatedWrite> =
        documents.lockLiveUnder(document.spaceId, document.header.path).map {
            RelatedWrite(transition(context, it, Along.TRASHED, at), RelatedChange.TRASHED)
        }

    // 이 문서와 함께 휴지통에 들어간 문서를 돌려준다. 돌려주기 전에 이 문서와 그 문서들이 모두 원래 경로로 돌아갈 수
    // 있는지 확인한다.
    fun planRestore(document: Document): List<Document> {
        val together = trashedTogether(document)
        val restoring = listOf(document) + together
        requireFree(document.spaceId, restoring.map { it.header.path }, restoring.map { it.id }.toSet())
        return together
    }

    fun restoreAlong(
        context: WriteContext,
        together: List<Document>,
        at: Instant,
    ): List<RelatedWrite> =
        together.map {
            RelatedWrite(transition(context, it, Along.RESTORED, at), RelatedChange.RESTORED)
        }

    fun trashedTogether(document: Document): List<Document> =
        document.lifecycle.trashedAt
            ?.let { documents.lockTrashedTogether(document.spaceId, document.header.path, it) }
            .orEmpty()

    fun purgeAlong(
        context: WriteContext,
        together: List<Document>,
    ) {
        together.forEach {
            documents.delete(it.id)
            journal.record(context, "document.purged", subjectOf(it), "${it.header.title}: $PURGED_ALONG")
        }
    }

    // 옮겨 갈 경로 전체를 조회 한 번으로 확인하고, 경로 목록 순서에서 처음 막힌 경로를 알린다. 잠그지 않는 확인이라
    // 그사이 다른 쓰기가 경로를 차지하면 저장할 때 활성 경로 유일 제약이 막는다.
    private fun requireFree(
        space: SpaceId,
        paths: List<DocumentPath>,
        moving: Set<DocumentId>,
    ) {
        val holders = documents.liveIdsAt(space, paths)
        val taken = paths.firstOrNull { path -> holders[path]?.let { it !in moving } == true }
        if (taken != null) throw PathTakenException(taken)
    }

    private fun transition(
        context: WriteContext,
        document: Document,
        along: Along,
        at: Instant,
    ): Document {
        val moved = along.transition.apply(PendingEdits(documents, journal).confirm(document), at) ?: return document
        val change = RevisionChange.of(originOf(context), along.summary, emptyList(), at).withKind(RevisionKind.TRANSITION)
        val saved = documents.update(moved, Revision.of(moved, change), amended = false)
        journal.confirmed(saved, change)
        journal.record(context, along.transition.kind, subjectOf(saved), "${saved.header.title}: ${along.summary}")
        return saved
    }

    private fun originOf(context: WriteContext): ChangeOrigin = ChangeOrigin(context.access.actor, context.source)

    private fun subjectOf(document: Document): ActivitySubject =
        ActivitySubject(document.spaceId.value, document.id.value, null, document.revision)

    private companion object {
        const val MOVED_ALONG = "상위 문서와 함께 경로 변경"
        const val PURGED_ALONG = "상위 문서와 함께 영구 삭제"
    }
}

// 다른 문서 때문에 일어나는 휴지통 이동과, 그 리비전에 붙는 요약이다.
private enum class Along(
    val transition: Transition,
    val summary: String,
) {
    TRASHED(Transition.TRASH, "상위 문서와 함께 휴지통으로 이동"),
    RESTORED(Transition.UNTRASH, "상위 문서와 함께 휴지통에서 복원"),
    PARENT_RESTORED(Transition.UNTRASH, "하위 문서와 함께 휴지통에서 복원"),
}

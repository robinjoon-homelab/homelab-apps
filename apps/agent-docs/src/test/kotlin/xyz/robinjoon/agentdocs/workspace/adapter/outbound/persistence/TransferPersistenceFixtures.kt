package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.domain.asset.Asset
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetContent
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetId
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetMediaType
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetOrigin
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.space.Space
import xyz.robinjoon.agentdocs.workspace.domain.thread.Anchor
import xyz.robinjoon.agentdocs.workspace.domain.thread.Comment
import xyz.robinjoon.agentdocs.workspace.domain.thread.CommentId
import xyz.robinjoon.agentdocs.workspace.domain.thread.CommentThread
import xyz.robinjoon.agentdocs.workspace.domain.thread.ThreadId
import xyz.robinjoon.agentdocs.workspace.domain.thread.ThreadLocation
import java.util.UUID

internal class TransferPersistenceFixtures(
    private val database: MigratedH2Database,
) {
    val source = database.inTransaction { insertSpace(PersistenceFixtures.space("source")) }
    val target = database.inTransaction { insertSpace(PersistenceFixtures.space("target")) }

    fun asset(
        space: Space,
        mediaType: AssetMediaType = AssetMediaType.PNG,
    ): Asset {
        val asset =
            Asset.upload(
                AssetId(UUID.randomUUID()),
                space.id,
                AssetContent.of(mediaType, byteArrayOf(1)),
                AssetOrigin("image.${mediaType.extension}", null, PersistenceFixtures.person, PersistenceFixtures.at),
            )
        return database.inTransaction { insertAsset(asset) }
    }

    // 설명에 이 마크다운을 적은 화면 하나짜리 문서다. 설명 속 첨부 링크도 문서의 참조로 센다.
    fun document(
        space: Space,
        path: String,
        description: String,
        history: Boolean = true,
    ): Document {
        val screen = PersistenceFixtures.screen("page01", "Page").let { it.withFields(it.fields + ("description" to description)) }
        val doc = PersistenceFixtures.document(space.id, path, listOf(screen))
        val revision = if (history) PersistenceFixtures.revisionOf(doc) else null
        return database.inTransaction { insertDocument(doc, revision) }
    }

    fun comment(
        document: Document,
        before: String,
        after: String?,
    ): CommentThread = comment(document.id, before, after)

    fun comment(
        document: DocumentId,
        before: String,
        after: String? = null,
    ): CommentThread {
        val comment = Comment.write(CommentId(UUID.randomUUID()), PersistenceFixtures.person, before, PersistenceFixtures.at)
        val thread =
            CommentThread.open(
                ThreadId(UUID.randomUUID()),
                ThreadLocation(
                    source.id,
                    document,
                    Anchor.Document,
                    1,
                ),
                comment,
                PersistenceFixtures.at,
            )
        val edited =
            if (after == null) {
                thread
            } else {
                thread.editComment(
                    comment.id,
                    PersistenceFixtures.person,
                    after,
                    PersistenceFixtures.at.plusSeconds(1),
                )
            }
        database.inTransaction { insertThread(edited) }
        return edited
    }
}

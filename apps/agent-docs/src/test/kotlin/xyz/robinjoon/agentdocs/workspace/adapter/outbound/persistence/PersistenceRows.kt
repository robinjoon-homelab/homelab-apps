package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.asset.Asset
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentHeader
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.document.history.Revision
import xyz.robinjoon.agentdocs.workspace.domain.space.Space
import xyz.robinjoon.agentdocs.workspace.domain.thread.CommentThread
import java.time.Instant

// These rows arrange foreign keys and query inputs without invoking a second repository.
internal fun insertSpace(space: Space): Space {
    SpacesTable.insert {
        it[id] = space.id.value
        it[slug] = space.slug.value
        it[name] = space.profile.name
        it[description] = space.profile.description
        it[createdAt] = space.createdAt.utc()
        it[archivedAt] = space.lifecycle.archivedAt?.utc()
    }
    space.profile.links.forEachIndexed { index, link ->
        SpaceLinksTable.insert {
            it[spaceId] = space.id.value
            it[position] = index
            it[kind] = link.kind
            it[value] = link.value
        }
    }
    return space
}

internal fun insertDocument(
    document: Document,
    revision: Revision? = PersistenceFixtures.revisionOf(document),
): Document {
    DocumentsTable.insert {
        it[id] = document.id.value
        it[createdAt] = document.lifecycle.createdAt.utc()
        DocumentRows.write(it, document)
    }
    if (revision != null) RevisionRows.insert(revision)
    return document
}

internal fun insertAsset(asset: Asset): Asset {
    AssetsTable.insert {
        it[id] = asset.id.value
        it[spaceId] = asset.spaceId.value
        it[mediaType] = asset.content.mediaType
        it[sizeBytes] = asset.content.size
        it[sha256] = asset.content.sha256
        it[fileName] = asset.origin.fileName
        it[sourceUrl] = asset.origin.sourceUrl
        uploader.write(it, asset.origin.uploadedBy)
        it[uploadedAt] = asset.origin.uploadedAt.utc()
    }
    return asset
}

internal fun insertThread(thread: CommentThread) {
    ThreadsTable.insert {
        it[id] = thread.id.value
        it[createdAt] =
            thread.progress.timeline.createdAt
                .utc()
        ThreadRows.write(it, thread)
    }
    ThreadRows.writeChildren(thread)
}

// 기능이 없어지기 전에 저장된 일반 문서다. 저장소로는 만들 수 없으므로 행을 직접 넣는다.
internal fun insertOrdinaryDocument(
    space: SpaceId,
    path: String,
    body: String,
    trashedAt: Instant? = null,
): DocumentId {
    val sample = PersistenceFixtures.document(space, path)
    val document = if (trashedAt == null) sample else requireNotNull(sample.trash(trashedAt))
    insertDocument(document)
    DocumentsTable.update({ DocumentsTable.id eq document.id.value }) {
        it[type] = DocumentHeader.ORDINARY
        it[DocumentsTable.body] = body
        it[searchText] = "${document.header.title}\n$body".lowercase()
    }
    DocumentRevisionsTable.update({ DocumentRevisionsTable.documentId eq document.id.value }) {
        it[type] = DocumentHeader.ORDINARY
        it[DocumentRevisionsTable.body] = body
    }
    return document.id
}

internal fun storedRevisions(id: DocumentId): List<ResultRow> =
    DocumentRevisionsTable
        .selectAll()
        .where { DocumentRevisionsTable.documentId eq id.value }
        .orderBy(DocumentRevisionsTable.revision)
        .toList()

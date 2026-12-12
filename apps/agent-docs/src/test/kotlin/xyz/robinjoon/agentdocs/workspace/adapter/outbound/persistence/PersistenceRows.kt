package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import xyz.robinjoon.agentdocs.workspace.domain.asset.Asset
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.document.history.Revision
import xyz.robinjoon.agentdocs.workspace.domain.lifecycle.LifecycleDefinition
import xyz.robinjoon.agentdocs.workspace.domain.space.Space
import xyz.robinjoon.agentdocs.workspace.domain.thread.CommentThread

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

internal fun insertDefinition(definition: LifecycleDefinition) {
    LifecycleDefinitionsTable.insert {
        it[id] = definition.id
        it[spaceId] = definition.spaceId?.value
        it[name] = definition.name
        it[builtIn] = definition.builtIn
        it[version] = definition.version
        it[startStateId] = definition.startStateId
    }
    definition.states.forEachIndexed { index, state ->
        LifecycleStatesTable.insert {
            it[id] = state.id
            it[definitionId] = definition.id
            it[position] = index
            it[name] = state.name
            it[meaning] = state.meaning
        }
    }
}

internal fun storedRevisions(id: DocumentId): List<ResultRow> =
    DocumentRevisionsTable
        .selectAll()
        .where { DocumentRevisionsTable.documentId eq id.value }
        .orderBy(DocumentRevisionsTable.revision)
        .toList()

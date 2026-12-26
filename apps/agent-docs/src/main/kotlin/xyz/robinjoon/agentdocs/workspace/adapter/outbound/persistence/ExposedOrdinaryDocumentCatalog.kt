package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import xyz.robinjoon.agentdocs.workspace.application.model.OrdinaryDocument
import xyz.robinjoon.agentdocs.workspace.application.port.output.OrdinaryDocumentCatalog
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentHeader
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId

class ExposedOrdinaryDocumentCatalog : OrdinaryDocumentCatalog {
    override fun find(id: DocumentId): OrdinaryDocument? = findAll(listOf(id)).singleOrNull()

    override fun findAll(ids: Collection<DocumentId>): List<OrdinaryDocument> {
        if (ids.isEmpty()) return emptyList()
        return DocumentsTable
            .selectAll()
            .where { (DocumentsTable.id inList ids.map { it.value }) and (DocumentsTable.type eq DocumentHeader.ORDINARY) }
            .map { OrdinaryDocument(DocumentRows.head(it), it[DocumentsTable.body], it[DocumentsTable.searchText]) }
    }

    override fun ids(): Set<DocumentId> =
        DocumentsTable
            .select(DocumentsTable.id)
            .where { DocumentsTable.type eq DocumentHeader.ORDINARY }
            .mapTo(HashSet()) { DocumentId(it[DocumentsTable.id]) }
}

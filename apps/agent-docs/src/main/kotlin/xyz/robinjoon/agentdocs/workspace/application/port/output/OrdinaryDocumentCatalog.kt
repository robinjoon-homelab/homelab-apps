package xyz.robinjoon.agentdocs.workspace.application.port.output

import xyz.robinjoon.agentdocs.workspace.application.model.OrdinaryDocument
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId

// 읽기만 남은 일반 문서를 찾는다. 화면 흐름 문서의 ID는 없는 ID로 다룬다.
interface OrdinaryDocumentCatalog {
    fun find(id: DocumentId): OrdinaryDocument?

    fun findAll(ids: Collection<DocumentId>): List<OrdinaryDocument>

    // 스페이스를 가리지 않은 모든 일반 문서의 ID다. 새로 생기지 않으므로 늘지 않는다.
    fun ids(): Set<DocumentId>
}

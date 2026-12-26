package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.jdbc.select
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentHeader
import java.util.UUID

// 문서 ID가 화면 흐름 문서를 가리키는 행만 고르는 조건이다. 스레드와 인박스 항목은 유형을 따로 적지 않으므로 문서에서
// 찾는다.
internal fun Column<UUID>.isFlowDocument(): Op<Boolean> =
    this inSubQuery DocumentsTable.select(DocumentsTable.id).where { DocumentsTable.type eq DocumentHeader.FLOW }

package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.select
import xyz.robinjoon.agentdocs.workspace.application.model.NavigationDocument
import xyz.robinjoon.agentdocs.workspace.application.model.NavigationPage
import xyz.robinjoon.agentdocs.workspace.application.port.output.NavigationCatalog
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentHeader
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import java.time.OffsetDateTime
import java.util.UUID

class ExposedNavigationCatalog : NavigationCatalog {
    override fun recent(
        userId: UUID,
        spaces: Set<SpaceId>,
        limit: Int,
    ): NavigationPage = personal(PersonalDocumentsTable.viewedAt, userId, spaces, limit)

    override fun favorites(
        userId: UUID,
        spaces: Set<SpaceId>,
        limit: Int,
    ): NavigationPage = personal(PersonalDocumentsTable.favoriteAt, userId, spaces, limit)

    // 필터, 개수 세기, 개수 제한을 SQL 문 하나로 처리한다. 그래서 문서 본문도, 개인 목록 전체도 읽지 않고, 그사이
    // 보기·즐겨찾기 기록이나 휴지통이 바뀌어도 총수는 페이지와 같은 행을 기준으로 센다. 창 집계는 LIMIT 전에
    // 계산하므로 limit이 1 이상이면 빈 페이지는 맞는 문서가 없다는 뜻이다.
    private fun personal(
        marked: Column<OffsetDateTime?>,
        userId: UUID,
        spaces: Set<SpaceId>,
        limit: Int,
    ): NavigationPage {
        require(limit >= 1) { "a personal page holds at least one document" }
        if (spaces.isEmpty()) return NavigationPage(emptyList(), 0)
        val total = PersonalDocumentsTable.documentId.count().over()
        val rows =
            PersonalDocumentsTable
                .join(DocumentsTable, JoinType.INNER, PersonalDocumentsTable.documentId, DocumentsTable.id)
                .join(SpacesTable, JoinType.INNER, DocumentsTable.spaceId, SpacesTable.id)
                .select(personalColumns + total)
                .where {
                    (PersonalDocumentsTable.userId eq userId) and marked.isNotNull() and
                        (DocumentsTable.spaceId inList spaces.map { it.value }) and DocumentsTable.trashedAt.isNull() and
                        (DocumentsTable.type eq DocumentHeader.FLOW)
                }.orderBy(marked to SortOrder.DESC, PersonalDocumentsTable.documentId to SortOrder.ASC)
                .limit(limit)
                .toList()
        val documents = rows.map(::navigationDocument)
        return NavigationPage(documents, rows.firstOrNull()?.get(total)?.toInt() ?: 0)
    }

    private fun navigationDocument(row: ResultRow): NavigationDocument =
        NavigationDocument(
            DocumentId(row[DocumentsTable.id]),
            SpaceId(row[DocumentsTable.spaceId]),
            row[SpacesTable.slug],
            row[SpacesTable.name],
            row[DocumentsTable.path],
            row[DocumentsTable.title],
            row[DocumentsTable.type],
        )

    private companion object {
        val personalColumns =
            listOf(
                DocumentsTable.id,
                DocumentsTable.spaceId,
                DocumentsTable.path,
                DocumentsTable.title,
                DocumentsTable.type,
                SpacesTable.slug,
                SpacesTable.name,
            )
    }
}

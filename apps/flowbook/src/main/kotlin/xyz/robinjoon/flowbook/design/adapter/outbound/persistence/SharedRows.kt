package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import xyz.robinjoon.flowbook.design.application.model.FlowRow
import xyz.robinjoon.flowbook.design.application.model.FlowVersion
import xyz.robinjoon.flowbook.design.application.model.Revision
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.flow.Stage
import xyz.robinjoon.flowbook.design.domain.space.GitRemote
import xyz.robinjoon.flowbook.design.domain.space.Space

/** 여러 저장소가 함께 쓰는 한 줄 읽기. */
internal object SpaceRows {
    fun read(row: ResultRow): Space =
        Space.restore(
            SpaceId(row[SpacesTable.id]),
            row[SpacesTable.name],
            row[SpacesTable.slug],
            row[SpacesTable.remotes].map(GitRemote::stored),
        )
}

/** 본문을 뺀 흐름. */
internal object FlowRows {
    val columns = listOf(FlowsTable.id, FlowsTable.space, FlowsTable.title, FlowsTable.path, FlowsTable.stage, FlowsTable.version)

    fun read(row: ResultRow) =
        FlowRow(
            id = FlowId(row[FlowsTable.id]),
            space = SpaceId(row[FlowsTable.space]),
            label = FlowLabel.stored(row[FlowsTable.title], row[FlowsTable.path]),
            stage = Stage.valueOf(row[FlowsTable.stage]),
            version = row[FlowsTable.version],
        )
}

/** 본문을 뺀 버전 기록. */
internal object VersionRows {
    val columns =
        listOf(
            FlowVersionsTable.version,
            FlowVersionsTable.summary,
            FlowVersionsTable.author,
            FlowVersionsTable.client,
            FlowVersionsTable.createdAt,
        )

    fun read(row: ResultRow): FlowVersion {
        val at = row[FlowVersionsTable.createdAt].toInstant()
        val revision = Revision(row[FlowVersionsTable.summary], row[FlowVersionsTable.author], row[FlowVersionsTable.client], at)
        return FlowVersion(row[FlowVersionsTable.version], revision)
    }
}

package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.LikePattern
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.select
import xyz.robinjoon.flowbook.design.application.model.FlowListQuery
import xyz.robinjoon.flowbook.design.application.model.FlowRow
import xyz.robinjoon.flowbook.design.application.port.output.FlowListStore
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.flow.Stage

class ExposedFlowListStore : FlowListStore {
    override fun list(query: FlowListQuery): List<FlowRow> {
        val rows =
            FlowsTable
                .select(FlowsTable.id, FlowsTable.space, FlowsTable.title, FlowsTable.path, FlowsTable.stage, FlowsTable.version)
                .where { FlowsTable.space inList query.spaces.map { it.value } }
                .andWhere { if (query.trashed) FlowsTable.trashedAt.isNotNull() else FlowsTable.trashedAt.isNull() }
        query.text?.lowercase()?.let { text ->
            val pattern = containing(text)
            rows.andWhere { (FlowsTable.title.lowerCase() like pattern) or (FlowsTable.path like pattern) }
        }
        query.after?.let { after ->
            rows.andWhere {
                (FlowsTable.path greater after.path) or
                    ((FlowsTable.path eq after.path) and (FlowsTable.id greater after.id.value))
            }
        }
        return rows.orderBy(FlowsTable.path).orderBy(FlowsTable.id).limit(query.limit).map {
            FlowRow(
                id = FlowId(it[FlowsTable.id]),
                space = SpaceId(it[FlowsTable.space]),
                label = FlowLabel.stored(it[FlowsTable.title], it[FlowsTable.path]),
                stage = Stage.valueOf(it[FlowsTable.stage]),
                version = it[FlowsTable.version],
            )
        }
    }

    // 검색어에 든 %와 _는 글자 그대로 찾는다.
    private fun containing(text: String): LikePattern {
        val literal = LikePattern.ofLiteral(text)
        return LikePattern("%${literal.pattern}%", literal.escapeChar)
    }
}

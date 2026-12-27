package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.select
import xyz.robinjoon.flowbook.design.application.model.AnchoredThread
import xyz.robinjoon.flowbook.design.application.model.SpaceRow
import xyz.robinjoon.flowbook.design.application.port.output.ThreadListStore
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.flow.FlowSnapshot
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus

class ExposedThreadListStore : ThreadListStore {
    override fun count(flow: FlowId): Map<ThreadStatus, Int> {
        val total = ThreadsTable.id.count()
        return ThreadsTable
            .select(ThreadsTable.status, total)
            .where { ThreadsTable.flow eq flow.value }
            .groupBy(ThreadsTable.status)
            .associate { ThreadStatus.valueOf(it[ThreadsTable.status]) to it[total].toInt() }
    }

    // 댓글을 단 버전이 지금 버전이면 본문을 두 번 읽지 않는다.
    override fun latest(
        spaces: Set<SpaceId>?,
        status: ThreadStatus?,
        limit: Int,
    ): List<AnchoredThread> {
        val rows =
            ThreadsTable
                .innerJoin(FlowsTable, { flow }, { FlowsTable.id })
                .innerJoin(SpacesTable, { FlowsTable.space }, { SpacesTable.id })
                .join(FlowVersionsTable, JoinType.LEFT) {
                    (FlowVersionsTable.flow eq FlowsTable.id) and (FlowVersionsTable.version eq ThreadsTable.version) and
                        (FlowVersionsTable.version neq FlowsTable.version)
                }.select(
                    ThreadRows.columns + FlowsTable.columns + SpacesTable.name + SpacesTable.slug + FlowVersionsTable.body +
                        FlowVersionsTable.format,
                ).where { FlowsTable.trashedAt.isNull() }
        if (spaces != null) rows.andWhere { FlowsTable.space inList spaces.map { it.value } }
        if (status != null) rows.andWhere { ThreadsTable.status eq status.name }
        return rows
            .orderBy(ThreadsTable.changedAt, SortOrder.DESC)
            .orderBy(ThreadsTable.id)
            .limit(limit)
            .map(::anchored)
    }

    private fun anchored(row: ResultRow): AnchoredThread {
        val thread = ThreadRows.read(row)
        val space = SpaceId(row[FlowsTable.space])
        val now =
            Flow.restore(
                FlowSnapshot(
                    id = thread.flow,
                    space = space,
                    label = FlowLabel.stored(row[FlowsTable.title], row[FlowsTable.path]),
                    content = FlowContentJson.read(row[FlowsTable.body], row[FlowsTable.format], null),
                    version = row[FlowsTable.version],
                ),
            )
        val earlier = row.getOrNull(FlowVersionsTable.body)
        val then =
            if (earlier ==
                null
            ) {
                now
            } else {
                now.asOf(thread.anchor.version, FlowContentJson.read(earlier, row[FlowVersionsTable.format], null))
            }
        return AnchoredThread(thread, then, now, SpaceRow(space, row[SpacesTable.name], row[SpacesTable.slug]))
    }
}

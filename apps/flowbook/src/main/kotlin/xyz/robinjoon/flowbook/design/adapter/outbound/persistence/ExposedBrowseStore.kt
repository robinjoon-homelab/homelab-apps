package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.select
import xyz.robinjoon.flowbook.design.application.model.FlowCard
import xyz.robinjoon.flowbook.design.application.model.FlowMark
import xyz.robinjoon.flowbook.design.application.model.FlowVersion
import xyz.robinjoon.flowbook.design.application.model.Revision
import xyz.robinjoon.flowbook.design.application.model.SpaceCard
import xyz.robinjoon.flowbook.design.application.model.SpaceHead
import xyz.robinjoon.flowbook.design.application.model.SpaceRow
import xyz.robinjoon.flowbook.design.application.model.ThreadCounts
import xyz.robinjoon.flowbook.design.application.port.output.BrowseStore
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus
import java.util.UUID

class ExposedBrowseStore : BrowseStore {
    override fun spaces(ids: Set<SpaceId>?): List<SpaceCard> {
        val rows =
            SpacesTable
                .innerJoin(KitsTable, { id }, { space })
                .select(SpacesTable.id, SpacesTable.name, SpacesTable.slug, KitsTable.released)
        if (ids != null) rows.where { SpacesTable.id inList ids.map { it.value } }
        val flows = flowCounts()
        val threads = threadCounts(FlowsTable.space, FlowsTable.trashedAt.isNull())
        return rows.orderBy(SpacesTable.name).map { row ->
            val id = row[SpacesTable.id]
            SpaceCard(
                space = SpaceRow(SpaceId(id), row[SpacesTable.name], row[SpacesTable.slug]),
                flows = flows[id] ?: 0,
                release = row[KitsTable.released].takeIf { it > 0 },
                threads = threads[id] ?: ThreadCounts(),
            )
        }
    }

    private fun flowCounts(): Map<UUID, Int> {
        val total = FlowsTable.id.count()
        return FlowsTable
            .select(FlowsTable.space, total)
            .where { FlowsTable.trashedAt.isNull() }
            .groupBy(FlowsTable.space)
            .associate { it[FlowsTable.space] to it[total].toInt() }
    }

    private fun threadCounts(
        by: Column<UUID>,
        condition: Op<Boolean>,
    ): Map<UUID, ThreadCounts> {
        val total = ThreadsTable.id.count()
        val rows =
            ThreadsTable
                .innerJoin(FlowsTable, { flow }, { id })
                .select(by, ThreadsTable.status, total)
                .where { condition and (ThreadsTable.status neq ThreadStatus.RESOLVED.name) }
                .groupBy(by, ThreadsTable.status)
                .map { Triple(it[by], it[ThreadsTable.status], it[total].toInt()) }
        return rows.groupBy { it.first }.mapValues { (_, counts) ->
            val byStatus = counts.associate { it.second to it.third }
            ThreadCounts(byStatus[ThreadStatus.OPEN.name] ?: 0, byStatus[ThreadStatus.ANSWERED.name] ?: 0)
        }
    }

    override fun space(slug: String): SpaceHead? =
        SpacesTable
            .innerJoin(KitsTable, { id }, { space })
            .select(SpacesTable.columns + KitsTable.released + KitsTable.revision + KitsTable.releasedRevision)
            .where { SpacesTable.slug eq slug }
            .singleOrNull()
            ?.let {
                SpaceHead(
                    space = SpaceRows.read(it),
                    release = it[KitsTable.released].takeIf { version -> version > 0 },
                    draftChanged = it[KitsTable.revision] != it[KitsTable.releasedRevision],
                )
            }

    override fun flows(space: SpaceId): List<FlowCard> {
        val threads = threadCounts(FlowsTable.id, FlowsTable.space eq space.value)
        return FlowsTable
            .innerJoin(FlowVersionsTable, { id }, { flow }) { FlowVersionsTable.version eq FlowsTable.version }
            .select(FlowRows.columns + VersionRows.columns)
            .where { (FlowsTable.space eq space.value) and FlowsTable.trashedAt.isNull() }
            .orderBy(FlowsTable.path)
            .map { FlowCard(FlowRows.read(it), VersionRows.read(it).revision, threads[it[FlowsTable.id]] ?: ThreadCounts()) }
    }

    override fun releases(
        space: SpaceId,
        limit: Int,
    ): List<FlowVersion> =
        KitReleasesTable
            .select(
                KitReleasesTable.version,
                KitReleasesTable.summary,
                KitReleasesTable.author,
                KitReleasesTable.client,
                KitReleasesTable.createdAt,
            ).where { KitReleasesTable.space eq space.value }
            .orderBy(KitReleasesTable.version, SortOrder.DESC)
            .limit(limit)
            .map {
                val at = it[KitReleasesTable.createdAt].toInstant()
                FlowVersion(
                    it[KitReleasesTable.version],
                    Revision(it[KitReleasesTable.summary], it[KitReleasesTable.author], it[KitReleasesTable.client], at),
                )
            }

    override fun mark(id: FlowId): FlowMark? =
        FlowsTable
            .innerJoin(SpacesTable, { space }, { SpacesTable.id })
            .select(
                FlowsTable.version,
                FlowsTable.discussion,
                FlowsTable.title,
                FlowsTable.path,
                SpacesTable.id,
                SpacesTable.name,
                SpacesTable.slug,
            ).where { (FlowsTable.id eq id.value) and FlowsTable.trashedAt.isNull() }
            .singleOrNull()
            ?.let {
                FlowMark(
                    version = it[FlowsTable.version],
                    discussion = it[FlowsTable.discussion],
                    label = FlowLabel.stored(it[FlowsTable.title], it[FlowsTable.path]),
                    space = SpaceRow(SpaceId(it[SpacesTable.id]), it[SpacesTable.name], it[SpacesTable.slug]),
                )
            }
}

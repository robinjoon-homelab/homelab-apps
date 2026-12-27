package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.flowbook.design.application.model.FlowVersion
import xyz.robinjoon.flowbook.design.application.model.Revision
import xyz.robinjoon.flowbook.design.application.port.output.FlowRepository
import xyz.robinjoon.flowbook.design.application.port.output.ReleaseStore
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowContent
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.flow.FlowSnapshot
import java.time.ZoneOffset

class ExposedFlowRepository(
    private val releases: ReleaseStore,
) : FlowRepository {
    override fun find(id: FlowId): Flow? = row(id).singleOrNull()?.let(::flow)

    override fun lock(id: FlowId): Flow? = row(id).forUpdate().singleOrNull()?.let(::flow)

    override fun contentsAt(
        id: FlowId,
        versions: Set<Int>,
    ): Map<Int, FlowContent> =
        FlowVersionsTable
            .innerJoin(FlowsTable, { flow }, { FlowsTable.id })
            .select(
                FlowsTable.space,
                FlowVersionsTable.version,
                FlowVersionsTable.body,
                FlowVersionsTable.format,
                FlowVersionsTable.kitVersion,
            ).where { (FlowVersionsTable.flow eq id.value) and (FlowVersionsTable.version inList versions) }
            .associate {
                val kit = catalog(SpaceId(it[FlowsTable.space]), it[FlowVersionsTable.kitVersion])
                it[FlowVersionsTable.version] to FlowContentJson.read(it[FlowVersionsTable.body], it[FlowVersionsTable.format], kit)
            }

    override fun versions(
        id: FlowId,
        limit: Int,
    ): List<FlowVersion> =
        FlowVersionsTable
            .select(
                FlowVersionsTable.version,
                FlowVersionsTable.summary,
                FlowVersionsTable.author,
                FlowVersionsTable.client,
                FlowVersionsTable.createdAt,
            ).where { FlowVersionsTable.flow eq id.value }
            .orderBy(FlowVersionsTable.version, SortOrder.DESC)
            .limit(limit)
            .map {
                val at = it[FlowVersionsTable.createdAt].toInstant()
                val revision = Revision(it[FlowVersionsTable.summary], it[FlowVersionsTable.author], it[FlowVersionsTable.client], at)
                FlowVersion(it[FlowVersionsTable.version], revision)
            }

    override fun add(
        flow: Flow,
        revision: Revision,
    ) {
        val body = FlowContentJson.write(flow.content)
        unlessTaken("path") {
            FlowsTable.insert {
                it[id] = flow.id.value
                it[space] = flow.space.value
                write(it, flow, body)
                write(it, flow)
            }
        }
        addVersion(flow, body, revision)
    }

    override fun save(
        flow: Flow,
        revision: Revision,
    ) {
        val body = FlowContentJson.write(flow.content)
        FlowsTable.update({ FlowsTable.id eq flow.id.value }) { write(it, flow, body) }
        addVersion(flow, body, revision)
    }

    override fun relabel(flow: Flow) {
        unlessTaken("path") { FlowsTable.update({ FlowsTable.id eq flow.id.value }) { write(it, flow) } }
    }

    private fun row(id: FlowId): Query = FlowsTable.selectAll().where { FlowsTable.id eq id.value }

    private fun write(
        row: UpdateBuilder<*>,
        flow: Flow,
        body: String,
    ) {
        row[FlowsTable.body] = body
        row[FlowsTable.format] = STORED_FORMAT
        row[FlowsTable.version] = flow.version
        row[FlowsTable.kitVersion] = flow.content.kit?.version
        row[FlowsTable.stage] = flow.stage.name
    }

    private fun write(
        row: UpdateBuilder<*>,
        flow: Flow,
    ) {
        row[FlowsTable.title] = flow.label.title
        row[FlowsTable.path] = flow.label.path
        row[FlowsTable.trashedAt] = flow.trashedAt?.atOffset(ZoneOffset.UTC)
    }

    private fun addVersion(
        saved: Flow,
        content: String,
        revision: Revision,
    ) {
        FlowVersionsTable.insert {
            it[flow] = saved.id.value
            it[version] = saved.version
            it[body] = content
            it[format] = STORED_FORMAT
            it[kitVersion] = saved.content.kit?.version
            it[summary] = revision.summary
            it[author] = revision.author
            it[client] = revision.client
            it[createdAt] = revision.at.atOffset(ZoneOffset.UTC)
        }
    }

    private fun flow(row: ResultRow): Flow {
        val space = SpaceId(row[FlowsTable.space])
        val kit = catalog(space, row[FlowsTable.kitVersion])
        return Flow.restore(
            FlowSnapshot(
                id = FlowId(row[FlowsTable.id]),
                space = space,
                label = FlowLabel.stored(row[FlowsTable.title], row[FlowsTable.path]),
                content = FlowContentJson.read(row[FlowsTable.body], row[FlowsTable.format], kit),
                version = row[FlowsTable.version],
                trashedAt = row[FlowsTable.trashedAt]?.toInstant(),
            ),
        )
    }

    private fun catalog(
        space: SpaceId,
        version: Int?,
    ): PartCatalog? = version?.let { checkNotNull(releases.find(space, it)) { "Kit release $it is missing." }.catalog(space) }
}

package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.space.GitRemote
import xyz.robinjoon.flowbook.design.domain.space.Space

class ExposedSpaceRepository : SpaceRepository {
    override fun find(id: SpaceId): Space? = row(id).singleOrNull()?.let(::space)

    override fun lock(id: SpaceId): Space? = row(id).forUpdate().singleOrNull()?.let(::space)

    override fun findBySlug(slug: String): Space? =
        SpacesTable
            .selectAll()
            .where { SpacesTable.slug eq slug }
            .singleOrNull()
            ?.let(::space)

    override fun findAll(ids: Set<SpaceId>?): List<Space> {
        val rows = SpacesTable.selectAll()
        if (ids != null) rows.where { SpacesTable.id inList ids.map { it.value } }
        return rows.orderBy(SpacesTable.name).map(::space)
    }

    override fun add(space: Space) {
        unlessTaken("slug") {
            SpacesTable.insert {
                it[id] = space.id.value
                it[name] = space.name
                it[slug] = space.slug
                it[remotes] = space.remotes.map(GitRemote::value)
            }
        }
    }

    override fun save(space: Space) {
        SpacesTable.update({ SpacesTable.id eq space.id.value }) {
            it[name] = space.name
            it[remotes] = space.remotes.map(GitRemote::value)
        }
    }

    private fun row(id: SpaceId): Query = SpacesTable.selectAll().where { SpacesTable.id eq id.value }

    private fun space(row: ResultRow) =
        Space.restore(
            SpaceId(row[SpacesTable.id]),
            row[SpacesTable.name],
            row[SpacesTable.slug],
            row[SpacesTable.remotes].map(GitRemote::stored),
        )
}

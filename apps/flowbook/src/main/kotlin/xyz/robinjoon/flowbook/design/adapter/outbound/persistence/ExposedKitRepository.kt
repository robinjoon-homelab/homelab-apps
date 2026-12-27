package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.flowbook.design.application.port.output.KitRepository
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.kit.Kit
import xyz.robinjoon.flowbook.design.domain.kit.KitSnapshot

class ExposedKitRepository : KitRepository {
    override fun find(space: SpaceId): Kit? = row(space).singleOrNull()?.let(::kit)

    override fun lock(space: SpaceId): Kit? = row(space).forUpdate().singleOrNull()?.let(::kit)

    override fun add(kit: Kit) {
        KitsTable.insert {
            it[space] = kit.space.value
            write(it, kit)
        }
    }

    override fun save(kit: Kit) {
        KitsTable.update({ KitsTable.space eq kit.space.value }) { write(it, kit) }
    }

    private fun row(space: SpaceId): Query = KitsTable.selectAll().where { KitsTable.space eq space.value }

    private fun write(
        row: UpdateBuilder<*>,
        kit: Kit,
    ) {
        row[KitsTable.draft] = KitDesignJson.write(kit.draft)
        row[KitsTable.format] = STORED_FORMAT
        row[KitsTable.revision] = kit.revision
        row[KitsTable.released] = kit.released
        row[KitsTable.releasedRevision] = kit.releasedRevision
    }

    private fun kit(row: ResultRow) =
        Kit.restore(
            KitSnapshot(
                space = SpaceId(row[KitsTable.space]),
                draft = KitDesignJson.read(row[KitsTable.draft], row[KitsTable.format]),
                revision = row[KitsTable.revision],
                released = row[KitsTable.released],
                releasedRevision = row[KitsTable.releasedRevision],
            ),
        )
}

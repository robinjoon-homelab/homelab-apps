package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.jdbc.select
import xyz.robinjoon.flowbook.application.model.SpaceSummary
import xyz.robinjoon.flowbook.application.port.output.SpaceCatalog

class ExposedSpaceCatalog : SpaceCatalog {
    override fun list(): List<SpaceSummary> =
        SpacesTable
            .select(SpacesTable.id, SpacesTable.name)
            .orderBy(SpacesTable.name)
            .map { SpaceSummary(it[SpacesTable.id], it[SpacesTable.name]) }
}

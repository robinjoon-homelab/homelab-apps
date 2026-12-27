package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import xyz.robinjoon.flowbook.design.application.model.UploadGrant
import xyz.robinjoon.flowbook.design.application.model.Uploader
import xyz.robinjoon.flowbook.design.application.port.output.UploadGrantStore
import xyz.robinjoon.flowbook.design.domain.SpaceId
import java.time.Instant
import java.time.ZoneOffset

class ExposedUploadGrantStore : UploadGrantStore {
    override fun add(
        grant: UploadGrant,
        now: Instant,
    ) {
        UploadGrantsTable.deleteWhere { expiresAt lessEq now.atOffset(ZoneOffset.UTC) }
        UploadGrantsTable.insert {
            it[secretHash] = grant.secretHash
            it[space] = grant.space.value
            it[description] = grant.description
            it[connection] = grant.by.connection
            it[author] = grant.by.login
            it[client] = grant.by.client
            it[expiresAt] = grant.expiresAt.atOffset(ZoneOffset.UTC)
        }
    }

    override fun find(secretHash: String): UploadGrant? = row(secretHash).singleOrNull()?.let(::grant)

    override fun lock(secretHash: String): UploadGrant? = row(secretHash).forUpdate().singleOrNull()?.let(::grant)

    override fun remove(secretHash: String) {
        UploadGrantsTable.deleteWhere { UploadGrantsTable.secretHash eq secretHash }
    }

    private fun row(secretHash: String): Query = UploadGrantsTable.selectAll().where { UploadGrantsTable.secretHash eq secretHash }

    private fun grant(row: ResultRow) =
        UploadGrant(
            secretHash = row[UploadGrantsTable.secretHash],
            space = SpaceId(row[UploadGrantsTable.space]),
            description = row[UploadGrantsTable.description],
            by = Uploader(row[UploadGrantsTable.connection], row[UploadGrantsTable.author], row[UploadGrantsTable.client]),
            expiresAt = row[UploadGrantsTable.expiresAt].toInstant(),
        )
}

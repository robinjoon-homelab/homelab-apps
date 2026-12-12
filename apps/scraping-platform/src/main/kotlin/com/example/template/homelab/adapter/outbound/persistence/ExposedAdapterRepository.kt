package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.application.model.RequestProcessingFailure
import com.example.template.homelab.application.model.RequestStage
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.SettingsConflictException
import com.example.template.homelab.domain.adapter.SettingsVersion
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.ObjectMapper
import java.util.UUID

class ExposedAdapterRepository(
    private val mapper: ObjectMapper,
) : AdapterRepository {
    override fun list(): List<HomelabAdapter> = HomelabAdapters.selectAll().orderBy(HomelabAdapters.slug).map(::read)

    override fun find(id: UUID): HomelabAdapter? = byId(id).singleOrNull()?.let(::read)

    override fun lock(id: UUID): HomelabAdapter? = byId(id).forUpdate().singleOrNull()?.let(::read)

    override fun findActive(slug: String): HomelabAdapter? =
        try {
            HomelabAdapters
                .selectAll()
                .where { (HomelabAdapters.slug eq slug) and (HomelabAdapters.active eq true) }
                .singleOrNull()
                ?.let(::read)
        } catch (failure: ExposedSQLException) {
            throw RequestProcessingFailure(RequestStage.INPUT, failure)
        }

    override fun add(adapter: HomelabAdapter) {
        uniquePath {
            HomelabAdapters.insert {
                it[id] = adapter.id.toString()
                write(it, adapter)
            }
        }
    }

    override fun update(adapter: HomelabAdapter) {
        uniquePath {
            val count = HomelabAdapters.update({ HomelabAdapters.id eq adapter.id.toString() }) { write(it, adapter) }
            check(count == 1)
        }
    }

    // A state change must not reserialize a previous version of the settings JSON.
    override fun updateState(
        id: UUID,
        active: Boolean,
    ) {
        val count = HomelabAdapters.update({ HomelabAdapters.id eq id.toString() }) { it[HomelabAdapters.active] = active }
        check(count == 1)
    }

    private fun byId(id: UUID): Query = HomelabAdapters.selectAll().where { HomelabAdapters.id eq id.toString() }

    private fun write(
        row: UpdateBuilder<*>,
        adapter: HomelabAdapter,
    ) {
        row[HomelabAdapters.slug] = adapter.current.settings.slug
        row[HomelabAdapters.active] = adapter.active
        row[HomelabAdapters.versions] = mapper.writeValueAsString(adapter.versions)
    }

    private fun read(row: ResultRow): HomelabAdapter =
        HomelabAdapter.rehydrate(
            UUID.fromString(row[HomelabAdapters.id]),
            row[HomelabAdapters.active],
            mapper.readValue(row[HomelabAdapters.versions], versionList),
        )

    private fun uniquePath(write: () -> Unit) {
        try {
            write()
        } catch (failure: ExposedSQLException) {
            if (failure.sqlState == "23505") {
                throw SettingsConflictException("이미 사용 중인 수신 경로입니다.", failure)
            }
            throw failure
        }
    }

    private companion object {
        val versionList = object : TypeReference<List<SettingsVersion>>() {}
    }
}

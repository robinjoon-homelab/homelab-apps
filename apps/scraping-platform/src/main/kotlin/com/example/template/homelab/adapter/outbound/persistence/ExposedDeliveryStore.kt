package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.application.model.Delivery
import com.example.template.homelab.application.model.RequestProcessingFailure
import com.example.template.homelab.application.model.RequestStage
import com.example.template.homelab.application.port.output.AppOutputWriteFailure
import com.example.template.homelab.application.port.output.DeliveryStore
import com.example.template.homelab.domain.adapter.JsonObject
import com.example.template.homelab.domain.adapter.OutputSettings
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.LoggerFactory
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.UUID

class ExposedDeliveryStore(
    private val mapper: ObjectMapper,
) : DeliveryStore {
    override fun add(
        id: UUID,
        settings: OutputSettings,
        values: JsonObject,
        now: Instant,
    ) {
        try {
            HomelabDeliveries.insert {
                it[HomelabDeliveries.id] = id.toString()
                it[nextAttempt] = now.toEpochMilli()
                it[destination] = mapper.writeValueAsString(settings)
                it[payload] = mapper.writeValueAsString(values)
            }
        } catch (failure: ExposedSQLException) {
            log.warn("Ingest {} could not reach the delivery queue (SQL state {})", id, failure.sqlState)
            throw RequestProcessingFailure(RequestStage.QUEUE)
        } catch (failure: JacksonException) {
            log.warn("Ingest {} could not serialize the delivery ({})", id, failure.javaClass.simpleName)
            throw RequestProcessingFailure(RequestStage.QUEUE)
        }
    }

    override fun dueIds(now: Instant): List<UUID> =
        HomelabDeliveries
            .select(HomelabDeliveries.id)
            .where { HomelabDeliveries.nextAttempt lessEq now.toEpochMilli() }
            .orderBy(HomelabDeliveries.nextAttempt)
            .limit(BATCH_SIZE)
            .map { UUID.fromString(it[HomelabDeliveries.id]) }

    override fun lockDue(
        id: UUID,
        now: Instant,
    ): Delivery? =
        HomelabDeliveries
            .selectAll()
            .where { (HomelabDeliveries.id eq id.toString()) and (HomelabDeliveries.nextAttempt lessEq now.toEpochMilli()) }
            .forUpdate()
            .singleOrNull()
            ?.let(::read)

    override fun remove(id: UUID) {
        HomelabDeliveries.deleteWhere { HomelabDeliveries.id eq id.toString() }
    }

    override fun postpone(
        id: UUID,
        until: Instant,
        failure: AppOutputWriteFailure?,
    ): Boolean {
        val affected =
            HomelabDeliveries.update({ HomelabDeliveries.id eq id.toString() }) {
                it[nextAttempt] = until.toEpochMilli()
            }
        if (failure != null) log.warn("App DB delivery {} will retry (SQL state {})", id, failure.sqlState)
        return affected == 1
    }

    private fun read(row: ResultRow): Delivery =
        Delivery(
            UUID.fromString(row[HomelabDeliveries.id]),
            mapper.readValue(row[HomelabDeliveries.destination], OutputSettings::class.java),
            row[HomelabDeliveries.payload],
        )

    private companion object {
        val log = LoggerFactory.getLogger(ExposedDeliveryStore::class.java)
        const val BATCH_SIZE = 10
    }
}

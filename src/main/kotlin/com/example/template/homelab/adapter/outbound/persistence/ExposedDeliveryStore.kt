package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.application.model.Delivery
import com.example.template.homelab.application.port.output.DeliveryStore
import com.example.template.homelab.domain.adapter.JsonObject
import com.example.template.homelab.domain.adapter.OutputSettings
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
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
        HomelabDeliveries.insert {
            it[HomelabDeliveries.id] = id.toString()
            it[nextAttempt] = now.toEpochMilli()
            it[destination] = mapper.writeValueAsString(settings)
            it[payload] = mapper.writeValueAsString(values)
        }
    }

    override fun due(now: Instant): List<Delivery> =
        HomelabDeliveries
            .selectAll()
            .where { HomelabDeliveries.nextAttempt lessEq now.toEpochMilli() }
            .orderBy(HomelabDeliveries.nextAttempt)
            .limit(BATCH_SIZE)
            .map(::read)

    override fun remove(id: UUID) {
        HomelabDeliveries.deleteWhere { HomelabDeliveries.id eq id.toString() }
    }

    override fun postpone(
        id: UUID,
        until: Instant,
    ) {
        HomelabDeliveries.update({ HomelabDeliveries.id eq id.toString() }) {
            it[nextAttempt] = until.toEpochMilli()
        }
    }

    private fun read(row: ResultRow): Delivery =
        Delivery(
            UUID.fromString(row[HomelabDeliveries.id]),
            mapper.readValue(row[HomelabDeliveries.destination], OutputSettings::class.java),
            row[HomelabDeliveries.payload],
        )

    private companion object {
        const val BATCH_SIZE = 10
    }
}

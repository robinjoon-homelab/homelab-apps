package com.example.template.homelab.application.port.output

import com.example.template.homelab.application.model.Delivery
import com.example.template.homelab.domain.adapter.JsonObject
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.PostgresConnection
import com.example.template.homelab.domain.adapter.PostgresCredentialRef
import java.time.Instant
import java.util.UUID

interface DeliveryStore {
    fun add(
        id: UUID,
        settings: OutputSettings,
        values: JsonObject,
        now: Instant,
    )

    fun due(now: Instant): List<Delivery>

    fun remove(id: UUID)

    fun postpone(
        id: UUID,
        until: Instant,
    )
}

interface PostgresGateway {
    fun check(
        connection: PostgresConnection,
        reference: PostgresCredentialRef?,
        newPassword: String?,
    )

    fun verify(settings: OutputSettings)

    fun insert(delivery: Delivery): Boolean
}

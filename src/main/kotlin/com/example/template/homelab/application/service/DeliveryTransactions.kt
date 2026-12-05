package com.example.template.homelab.application.service

import com.example.template.homelab.application.port.output.AppOutputStore
import com.example.template.homelab.application.port.output.AppOutputWriteFailure
import com.example.template.homelab.application.port.output.DeliveryStore
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.domain.adapter.OutputSource
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID

@Transactional
class DeliveryTransactions(
    private val deliveries: DeliveryStore,
    private val appOutput: AppOutputStore,
    private val postgres: PostgresGateway,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun dueIds(): List<UUID> = deliveries.dueIds(clock.instant())

    fun deliver(id: UUID) {
        val delivery = deliveries.lockDue(id, clock.instant()) ?: return
        when {
            delivery.settings.source == OutputSource.APP_DB -> {
                appOutput.insert(delivery)
                deliveries.remove(id)
            }

            postgres.insert(delivery) -> {
                deliveries.remove(id)
            }

            else -> {
                deliveries.postpone(id, retryAt())
            }
        }
    }

    fun retry(
        id: UUID,
        failure: AppOutputWriteFailure,
    ) = deliveries.postpone(id, retryAt(), failure)

    private fun retryAt(): Instant = clock.instant().plusSeconds(30)
}

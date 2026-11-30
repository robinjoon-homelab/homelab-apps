package com.example.template.homelab.application.service

import com.example.template.homelab.application.model.Delivery
import com.example.template.homelab.application.port.input.DeliveryUseCase
import com.example.template.homelab.application.port.output.DeliveryStore
import com.example.template.homelab.application.port.output.PostgresGateway
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Transactional
class DeliveryService(
    private val deliveries: DeliveryStore,
    private val postgres: PostgresGateway,
    private val clock: Clock,
) : DeliveryUseCase {
    // A crash after PostgreSQL commits can repeat delivery. Removing before the commit would lose it.
    override fun deliverDue() {
        deliveries.due(clock.instant()).forEach(::deliver)
    }

    private fun deliver(delivery: Delivery) {
        if (postgres.insert(delivery)) {
            deliveries.remove(delivery.id)
        } else {
            deliveries.postpone(delivery.id, clock.instant().plusSeconds(RETRY_SECONDS))
        }
    }

    companion object {
        private const val RETRY_SECONDS = 30L
    }
}

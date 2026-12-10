package com.example.template.homelab.adapter.inbound.scheduling

import com.example.template.homelab.application.port.input.DeliveryUseCase
import org.springframework.scheduling.annotation.Scheduled

class HomelabDeliverySchedule(
    private val delivery: DeliveryUseCase,
) {
    @Scheduled(fixedDelay = 2000, initialDelay = 2000)
    fun poll() = delivery.deliverDue()
}

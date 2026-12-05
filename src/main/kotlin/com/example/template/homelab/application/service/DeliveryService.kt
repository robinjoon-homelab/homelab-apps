package com.example.template.homelab.application.service

import com.example.template.homelab.application.port.input.DeliveryUseCase
import com.example.template.homelab.application.port.output.AppOutputWriteFailure
import java.util.UUID

class DeliveryService(
    private val transactions: DeliveryTransactions,
) : DeliveryUseCase {
    // Release the polling connection before starting any per-row transaction.
    override fun deliverDue() {
        transactions.dueIds().forEach(::deliver)
    }

    private fun deliver(id: UUID) {
        try {
            transactions.deliver(id)
        } catch (failure: AppOutputWriteFailure) {
            transactions.retry(id, failure)
        }
    }
}

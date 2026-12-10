package com.example.template.homelab.application.service

import com.example.template.homelab.application.port.input.DeliveryUseCase
import com.example.template.homelab.application.port.input.RequestHistoryUseCase
import com.example.template.homelab.application.port.output.AppOutputWriteFailure
import java.util.UUID

class DeliveryService(
    private val transactions: DeliveryTransactions,
    private val history: RequestHistoryUseCase,
) : DeliveryUseCase {
    // Release the polling connection before starting any per-row transaction.
    override fun deliverDue() {
        transactions.dueIds().forEach(::deliver)
    }

    private fun deliver(id: UUID) {
        val outcome =
            try {
                transactions.deliver(id)
            } catch (failure: AppOutputWriteFailure) {
                transactions.retry(id, failure)
            }
        // The proxied delivery transaction has already committed.
        if (outcome != null) history.delivered(id, outcome)
    }
}

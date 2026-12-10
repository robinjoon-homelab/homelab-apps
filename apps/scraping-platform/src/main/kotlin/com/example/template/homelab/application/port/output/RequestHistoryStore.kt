package com.example.template.homelab.application.port.output

import com.example.template.homelab.application.model.DeliveryOutcome
import com.example.template.homelab.application.model.ReceivedRequest
import com.example.template.homelab.application.model.RequestDetail
import com.example.template.homelab.application.model.RequestResult
import com.example.template.homelab.application.model.RequestSummary
import java.util.UUID

interface RequestHistoryStore {
    fun list(): List<RequestSummary>

    fun find(id: UUID): RequestDetail?

    fun add(request: ReceivedRequest)

    fun recordResult(
        id: UUID,
        result: RequestResult,
    )

    fun recordDelivery(
        id: UUID,
        outcome: DeliveryOutcome,
    )

    fun reportWriteFailure(
        id: UUID,
        failureType: String,
    )
}

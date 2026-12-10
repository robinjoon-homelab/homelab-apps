package com.example.template.homelab.application.port.input

import com.example.template.homelab.application.model.DeliveryOutcome
import com.example.template.homelab.application.model.ReceivedRequest
import com.example.template.homelab.application.model.RequestDetail
import com.example.template.homelab.application.model.RequestFilter
import com.example.template.homelab.application.model.RequestPage
import com.example.template.homelab.application.model.RequestResult
import java.util.UUID

interface RequestHistoryUseCase {
    fun list(filter: RequestFilter): RequestPage

    fun find(id: UUID): RequestDetail?

    fun started(request: ReceivedRequest)

    fun responded(
        id: UUID,
        result: RequestResult,
    )

    fun delivered(
        id: UUID,
        outcome: DeliveryOutcome,
    )
}

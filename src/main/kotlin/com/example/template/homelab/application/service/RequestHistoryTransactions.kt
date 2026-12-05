package com.example.template.homelab.application.service

import com.example.template.homelab.application.model.DeliveryOutcome
import com.example.template.homelab.application.model.ReceivedRequest
import com.example.template.homelab.application.model.RequestDetail
import com.example.template.homelab.application.model.RequestResult
import com.example.template.homelab.application.model.RequestSummary
import com.example.template.homelab.application.port.output.RequestHistoryStore
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Transactional(readOnly = true)
class RequestHistoryTransactions(
    private val store: RequestHistoryStore,
) {
    fun list(): List<RequestSummary> = store.list()

    fun find(id: UUID): RequestDetail? = store.find(id)

    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun started(request: ReceivedRequest) = store.add(request)

    @Transactional
    fun responded(
        id: UUID,
        result: RequestResult,
    ) = store.recordResult(id, result)

    @Transactional
    fun delivered(
        id: UUID,
        outcome: DeliveryOutcome,
    ) = store.recordDelivery(id, outcome)
}

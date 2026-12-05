package com.example.template.homelab.application.service

import com.example.template.homelab.application.model.DeliveryOutcome
import com.example.template.homelab.application.model.ReceivedRequest
import com.example.template.homelab.application.model.RequestDetail
import com.example.template.homelab.application.model.RequestFilter
import com.example.template.homelab.application.model.RequestPage
import com.example.template.homelab.application.model.RequestResult
import com.example.template.homelab.application.port.input.RequestHistoryUseCase
import com.example.template.homelab.application.port.output.RequestHistoryStore
import java.util.UUID

class RequestHistoryService(
    private val transactions: RequestHistoryTransactions,
    private val store: RequestHistoryStore,
) : RequestHistoryUseCase {
    override fun list(filter: RequestFilter): RequestPage {
        val matched =
            transactions.list().filter {
                (filter.adapterId == null || it.adapterId == filter.adapterId) && (filter.status == null || it.status == filter.status)
            }
        val offset = ((filter.page.toLong() - 1) * filter.size).coerceAtMost(matched.size.toLong()).toInt()
        return RequestPage(matched.drop(offset).take(filter.size), filter.page, filter.size, matched.size)
    }

    override fun find(id: UUID): RequestDetail? = transactions.find(id)

    override fun started(request: ReceivedRequest) = record(request.id) { transactions.started(request) }

    override fun responded(
        id: UUID,
        result: RequestResult,
    ) = record(id) { transactions.responded(id, result) }

    override fun delivered(
        id: UUID,
        outcome: DeliveryOutcome,
    ) = record(id) { transactions.delivered(id, outcome) }

    // Only the independent observation is best-effort, including a failure during its commit.
    private inline fun record(
        id: UUID,
        write: () -> Unit,
    ) {
        runCatching(write).getOrElse { failure ->
            if (failure !is RuntimeException) throw failure
            store.reportWriteFailure(id, failure.javaClass.simpleName)
        }
    }
}

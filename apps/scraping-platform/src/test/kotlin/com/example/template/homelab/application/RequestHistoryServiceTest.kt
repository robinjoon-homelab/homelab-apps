package com.example.template.homelab.application

import com.example.template.homelab.application.model.RequestFilter
import com.example.template.homelab.application.model.RequestPage
import com.example.template.homelab.application.model.RequestStage
import com.example.template.homelab.application.model.RequestStatus
import com.example.template.homelab.application.model.RequestSummary
import com.example.template.homelab.application.service.RequestHistoryService
import com.example.template.homelab.application.service.RequestHistoryTransactions
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class RequestHistoryServiceTest {
    @Test
    fun `apply both filters to the retained window before paging in receipt order`() {
        val transactions = mockk<RequestHistoryTransactions>()
        val service = RequestHistoryService(transactions, mockk())
        val id = UUID.randomUUID()
        val newest =
            RequestSummary(
                UUID.randomUUID(),
                Instant.EPOCH.toString(),
                id,
                "센서",
                "sensor",
                1,
                202,
                RequestStatus.STORED,
                RequestStage.STORAGE,
                null,
            )
        val older = newest.copy(id = UUID.randomUUID())
        val other = newest.copy(id = UUID.randomUUID(), adapterId = UUID.randomUUID())
        val pending = newest.copy(id = UUID.randomUUID(), status = RequestStatus.PENDING, stage = RequestStage.QUEUE)
        every { transactions.list() } returns listOf(newest, other, pending, older)

        val filter = RequestFilter(id, RequestStatus.STORED, 2, 1)
        assertThat(service.list(filter)).isEqualTo(RequestPage(listOf(older), 2, 1, 2))
        assertThat(service.list(filter.copy(page = Int.MAX_VALUE, size = 100))).isEqualTo(RequestPage(emptyList(), Int.MAX_VALUE, 100, 2))
        assertThat(service.list(RequestFilter(null, null, 1, 20)).items).containsExactly(newest, other, pending, older)
        assertThat(service.list(RequestFilter(id, null, 1, 20)).items).containsExactly(newest, pending, older)
        assertThat(service.list(RequestFilter(null, RequestStatus.STORED, 1, 20)).items).containsExactly(newest, other, older)
    }
}

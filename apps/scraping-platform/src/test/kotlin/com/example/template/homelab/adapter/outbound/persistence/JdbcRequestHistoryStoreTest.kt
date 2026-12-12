package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.adapterSettings
import com.example.template.homelab.application.model.ActiveIngestAdapter
import com.example.template.homelab.application.model.DeliveryOutcome
import com.example.template.homelab.application.model.ReceivedRequest
import com.example.template.homelab.application.model.RequestDetail
import com.example.template.homelab.application.model.RequestResult
import com.example.template.homelab.application.model.RequestSnapshot
import com.example.template.homelab.application.model.RequestStage
import com.example.template.homelab.application.model.RequestStatus
import com.example.template.homelab.application.model.RequestSummary
import com.example.template.homelab.application.model.RequestTarget
import com.example.template.homelab.application.model.SnapshotKind
import com.example.template.homelab.domain.adapter.OutputSource
import com.example.template.support.persistence.MigratedH2Database
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class JdbcRequestHistoryStoreTest {
    private val db = MigratedH2Database()
    private val adapter = ActiveIngestAdapter(UUID.randomUUID(), 7, adapterSettings())
    private val request = ReceivedRequest(UUID.randomUUID(), Instant.EPOCH, adapter)
    private val input = RequestSnapshot(SnapshotKind.JSON, """{"device":{"id":"d1"}}""")
    private val output = RequestSnapshot(SnapshotKind.JSON, """{"device_id":"d1"}""")
    private val accepted = RequestResult(202, RequestStage.QUEUE, input = input, output = output)

    @AfterEach
    fun close() = db.close()

    @Test
    fun `the 301st equal timestamp evicts the first receipt globally and late updates cannot revive it`() {
        val second = adapter.copy(id = UUID.randomUUID(), settings = adapter.settings.copy(slug = "other"))
        val requests = List(301) { request.copy(id = UUID.randomUUID(), adapter = if (it % 2 == 0) adapter else second) }
        store {
            requests.take(300).forEach {
                add(it)
                recordResult(it.id, accepted)
            }
        }
        val expected = requests.reversed().map { it.id }
        assertThat(store { list() }.map { it.id }).containsExactlyElementsOf(expected.drop(1))
        val evicted = requests.first().id
        val newest = requests.last()
        store {
            add(newest)
            recordDelivery(newest.id, DeliveryOutcome.STORED)
        }
        assertThat(store { find(newest.id) }).isNull()
        assertThat(store { list() }.map { it.id }).containsExactlyElementsOf(expected.drop(1).dropLast(1))
        store {
            recordResult(newest.id, accepted)
            recordResult(evicted, accepted)
            recordDelivery(evicted, DeliveryOutcome.RETRYING)
            add(request.copy(receivedAt = Instant.EPOCH.minusMillis(1)))
        }
        val recent = store { list() }
        assertThat(recent.map { it.id }).containsExactlyElementsOf(expected.take(300))
        assertThat(recent.first().status).isEqualTo(RequestStatus.STORED)
        assertThat(store { find(evicted) }).isNull()
        db.inTransaction {
            val ids =
                fixtureJdbc().queryForList(
                    "SELECT request_id FROM homelab_request_history ORDER BY receipt_order DESC",
                    String::class.java,
                )
            assertThat(ids).containsExactlyElementsOf(expected.take(300).map(UUID::toString))
        }
    }

    @Test
    fun `an acknowledged receipt is pending and only a successful delivery confirms storage`() {
        store {
            add(request)
            recordResult(request.id, accepted)
        }
        val pending = store { list().single() }
        assertThat(pending.httpStatus).isEqualTo(202)
        assertThat(pending.status).isEqualTo(RequestStatus.PENDING)
        assertThat(pending.stage).isEqualTo(RequestStage.QUEUE)
        store { recordDelivery(request.id, DeliveryOutcome.STORED) }
        assertThat(store { find(request.id) }?.summary).isEqualTo(pending.copy(status = RequestStatus.STORED, stage = RequestStage.STORAGE))
    }

    @Test
    fun `early retries keep their storage reason and response snapshots until stored`() {
        val id = request.id
        store {
            add(request)
            recordDelivery(id, DeliveryOutcome.RETRYING)
            recordResult(id, accepted)
        }
        val retry = DeliveryOutcome.RETRYING
        val summary =
            RequestSummary(id, "1970-01-01T00:00:00Z", adapter.id, "샘플 수집", "lab", 7, 202, retry.status, RequestStage.STORAGE, retry.reason)
        val target = RequestTarget(OutputSource.EXTERNAL, "lab", "public", "readings")
        assertThat(store { list() }).containsExactly(summary)
        assertThat(store { find(id) }).isEqualTo(RequestDetail(summary, target, input, output))

        store {
            recordDelivery(id, DeliveryOutcome.STORED)
            recordDelivery(id, DeliveryOutcome.RETRYING)
        }
        val stored = summary.copy(status = RequestStatus.STORED, reason = null)
        assertThat(store { find(id) }).isEqualTo(RequestDetail(stored, target, input, output))
    }

    @Test
    fun `app output keeps the failure stage and independent snapshot omissions`() {
        val appOutput = adapter.settings.output.copy(source = OutputSource.APP_DB, connection = null, schema = "adapter_output")
        val appRequest = request.copy(adapter = adapter.copy(settings = adapter.settings.copy(output = appOutput)))
        val omitted = RequestSnapshot(SnapshotKind.TOO_LARGE, reason = "4 KiB 초과")
        val missing = RequestSnapshot(SnapshotKind.NONE)
        store {
            add(appRequest)
            recordResult(request.id, RequestResult(400, RequestStage.SCHEMA, "필수 필드 없음", omitted, missing))
            recordDelivery(request.id, DeliveryOutcome.STORED)
        }
        val detail = requireNotNull(store { find(request.id) })
        assertThat(detail.summary.httpStatus).isEqualTo(400)
        assertThat(detail.summary.status).isEqualTo(RequestStatus.FAILED)
        assertThat(detail.summary.stage).isEqualTo(RequestStage.SCHEMA)
        assertThat(detail.summary.reason).isEqualTo("필수 필드 없음")
        assertThat(detail.target).isEqualTo(RequestTarget(OutputSource.APP_DB, null, "adapter_output", "readings"))
        assertThat(detail.input).isEqualTo(omitted)
        assertThat(detail.output).isEqualTo(missing)
    }

    private fun <T> store(block: JdbcRequestHistoryStore.() -> T): T = db.inTransaction { JdbcRequestHistoryStore(fixtureJdbc()).block() }
}

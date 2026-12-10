package com.example.template.homelab.adapter.outbound.persistence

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
import com.example.template.homelab.application.port.output.RequestHistoryStore
import com.example.template.homelab.domain.adapter.OutputSource
import org.slf4j.LoggerFactory
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

class JdbcRequestHistoryStore(
    private val jdbc: JdbcTemplate,
) : RequestHistoryStore {
    override fun list(): List<RequestSummary> = jdbc.query(LIST_SQL) { row, _ -> summary(row) }

    override fun find(id: UUID): RequestDetail? = jdbc.query(DETAIL_SQL, { row, _ -> detail(row) }, id.toString()).singleOrNull()

    override fun add(request: ReceivedRequest) {
        val settings = request.adapter.settings
        val target = settings.output
        // Serialize retention across instances. The visible row cap holds at every committed boundary.
        check(jdbc.queryForObject(LOCK_SQL, Int::class.java) == 1)
        jdbc.update(
            INSERT_SQL,
            request.id.toString(),
            request.receivedAt.toEpochMilli(),
            request.adapter.id.toString(),
            settings.name,
            settings.slug,
            request.adapter.version,
            target.source.name,
            target.connection?.database,
            target.schema,
            target.table,
        )
        jdbc.update(PRUNE_SQL)
    }

    override fun recordResult(
        id: UUID,
        result: RequestResult,
    ) {
        val status = if (result.httpStatus == 202) RequestStatus.PENDING else RequestStatus.FAILED
        jdbc.update(
            RESULT_SQL,
            result.httpStatus,
            status.name,
            result.stage.name,
            result.reason,
            result.input.kind.name,
            result.input.json,
            result.input.reason,
            result.output.kind.name,
            result.output.json,
            result.output.reason,
            id.toString(),
        )
    }

    override fun recordDelivery(
        id: UUID,
        outcome: DeliveryOutcome,
    ) {
        jdbc.update(DELIVERY_SQL, outcome.status.name, RequestStage.STORAGE.name, outcome.reason, id.toString())
    }

    override fun reportWriteFailure(
        id: UUID,
        failureType: String,
    ) {
        log.warn("Recent request {} history update failed ({})", id, failureType)
    }

    private fun summary(row: ResultSet): RequestSummary =
        RequestSummary(
            UUID.fromString(row.getString("request_id")),
            Instant.ofEpochMilli(row.getLong("received_at")).toString(),
            UUID.fromString(row.getString("adapter_id")),
            row.getString("adapter_name"),
            row.getString("slug"),
            row.getInt("config_version"),
            row.getInt("http_status"),
            RequestStatus.valueOf(row.getString("processing_status")),
            RequestStage.valueOf(row.getString("processing_stage")),
            row.getString("reason"),
        )

    private fun detail(row: ResultSet): RequestDetail =
        RequestDetail(
            summary(row),
            RequestTarget(
                OutputSource.valueOf(row.getString("target_source")),
                row.getString("target_database"),
                row.getString("target_schema"),
                row.getString("target_table"),
            ),
            snapshot(row, "input"),
            snapshot(row, "output"),
        )

    private fun snapshot(
        row: ResultSet,
        prefix: String,
    ): RequestSnapshot =
        RequestSnapshot(
            SnapshotKind.valueOf(row.getString("${prefix}_kind")),
            row.getString("${prefix}_json"),
            row.getString("${prefix}_reason"),
        )

    private companion object {
        val log = LoggerFactory.getLogger(JdbcRequestHistoryStore::class.java)
        const val SUMMARY_COLUMNS =
            "request_id, received_at, adapter_id, adapter_name, slug, config_version, http_status, processing_status, processing_stage, reason"
        const val LIST_SQL =
            "SELECT $SUMMARY_COLUMNS FROM homelab_request_history WHERE http_status IS NOT NULL ORDER BY received_at DESC, receipt_order DESC"
        const val DETAIL_SQL =
            "SELECT * FROM homelab_request_history WHERE request_id = ? AND http_status IS NOT NULL"
        const val LOCK_SQL =
            "SELECT singleton FROM homelab_request_history_lock WHERE singleton = 1 FOR UPDATE"
        const val INSERT_SQL =
            "INSERT INTO homelab_request_history (request_id, received_at, adapter_id, adapter_name, slug, config_version, " +
                "target_source, target_database, target_schema, target_table) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
        const val PRUNE_SQL =
            "DELETE FROM homelab_request_history WHERE receipt_order IN (" +
                "SELECT receipt_order FROM homelab_request_history ORDER BY received_at DESC, receipt_order DESC OFFSET 300 ROWS)"
        const val RESULT_SQL =
            "UPDATE homelab_request_history SET http_status = ?, processing_status = COALESCE(processing_status, ?), " +
                "processing_stage = CASE WHEN processing_status IS NULL THEN ? ELSE processing_stage END, " +
                "reason = CASE WHEN processing_status IS NULL THEN ? ELSE reason END, " +
                "input_kind = ?, input_json = ?, input_reason = ?, output_kind = ?, output_json = ?, output_reason = ? WHERE request_id = ?"
        const val DELIVERY_SQL =
            "UPDATE homelab_request_history SET processing_status = ?, processing_stage = ?, reason = ? WHERE request_id = ? " +
                "AND (processing_status IS NULL OR processing_status <> 'STORED') " +
                "AND (http_status IS NULL OR http_status = 202 OR processing_stage IN ('QUEUE', 'STORAGE'))"
    }
}

package com.example.template.homelab.application.model

import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.OutputSource
import java.time.Instant
import java.util.UUID

data class ActiveIngestAdapter(
    val id: UUID,
    val version: Int,
    val settings: AdapterSettings,
)

data class ReceivedRequest(
    val id: UUID,
    val receivedAt: Instant,
    val adapter: ActiveIngestAdapter,
)

enum class RequestStatus { PENDING, RETRYING, STORED, FAILED }

enum class RequestStage { INPUT, SCHEMA, TRANSFORM, MAPPING, QUEUE, STORAGE }

class RequestProcessingFailure(
    val stage: RequestStage,
    cause: Throwable? = null,
) : RuntimeException("요청 처리를 완료하지 못했습니다.", cause)

enum class SnapshotKind { JSON, TOO_LARGE, UNAVAILABLE, NONE }

data class RequestSnapshot(
    val kind: SnapshotKind,
    val json: String? = null,
    val reason: String? = null,
)

data class RequestResult(
    val httpStatus: Int,
    val stage: RequestStage,
    val reason: String? = null,
    val input: RequestSnapshot = RequestSnapshot(SnapshotKind.NONE),
    val output: RequestSnapshot = RequestSnapshot(SnapshotKind.NONE),
)

enum class DeliveryOutcome(
    val status: RequestStatus,
    val reason: String?,
) {
    STORED(RequestStatus.STORED, null),
    RETRYING(RequestStatus.RETRYING, "DB 저장 결과를 확인하지 못해 같은 요청을 재시도합니다."),
}

data class RequestSummary
    // quality-exception: The read API exposes receipt identity and processing status as flat table columns.
    @Suppress("LongParameterList")
    constructor(
        val id: UUID,
        val receivedAt: String,
        val adapterId: UUID,
        val adapterName: String,
        val slug: String,
        val version: Int,
        val httpStatus: Int,
        val status: RequestStatus,
        val stage: RequestStage,
        val reason: String?,
    )

data class RequestTarget(
    val source: OutputSource,
    val database: String?,
    val schema: String,
    val table: String,
)

data class RequestDetail(
    val summary: RequestSummary,
    val target: RequestTarget,
    val input: RequestSnapshot,
    val output: RequestSnapshot,
)

data class RequestFilter(
    val adapterId: UUID?,
    val status: RequestStatus?,
    val page: Int,
    val size: Int,
)

data class RequestPage(
    val items: List<RequestSummary>,
    val page: Int,
    val size: Int,
    val total: Int,
)

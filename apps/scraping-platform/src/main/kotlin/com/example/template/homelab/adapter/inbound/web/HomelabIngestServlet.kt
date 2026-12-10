package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.application.model.ActiveIngestAdapter
import com.example.template.homelab.application.model.ReceivedRequest
import com.example.template.homelab.application.model.RequestProcessingFailure
import com.example.template.homelab.application.model.RequestResult
import com.example.template.homelab.application.model.RequestSnapshot
import com.example.template.homelab.application.model.RequestStage
import com.example.template.homelab.application.model.SnapshotKind
import com.example.template.homelab.application.port.input.IngestUseCase
import com.example.template.homelab.application.port.input.RequestHistoryUseCase
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.JsonObject
import jakarta.servlet.http.HttpServlet
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.dao.DataAccessException
import org.springframework.transaction.TransactionException
import tools.jackson.databind.ObjectMapper
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.time.Clock
import java.util.UUID

class HomelabIngestServlet(
    private val ingest: IngestUseCase,
    private val json: AdapterJson,
    private val mapper: ObjectMapper,
    private val token: String?,
    private val history: RequestHistoryUseCase,
    private val clock: Clock,
) : HttpServlet() {
    private val snapshots = RequestSnapshotJson(mapper)

    override fun doPost(
        request: HttpServletRequest,
        response: HttpServletResponse,
    ) {
        val receivedAt = clock.instant()
        val slug = request.pathInfo?.removePrefix("/") ?: return empty(response, 404)
        val adapter = findActive(slug, response) ?: return
        if (!authorized(request.getHeader("Authorization"))) return empty(response, 401)
        val received = ReceivedRequest(UUID.randomUUID(), receivedAt, adapter)
        history.started(received)
        val reply = handle(request, received)
        history.responded(received.id, reply.result)
        response.setHeader("X-Request-Id", received.id.toString())
        writeResponse(response, reply, received.id)
    }

    private fun findActive(
        slug: String,
        response: HttpServletResponse,
    ): ActiveIngestAdapter? =
        runCatching { ingest.start(slug).also { if (it == null) response.status = 404 } }.getOrElse { failure ->
            if (failure !is RequestProcessingFailure && failure !is TransactionException && failure !is DataAccessException) throw failure
            log.warn("Active ingest route could not be checked ({})", failure.javaClass.simpleName)
            response.status = 500
            null
        }

    private fun handle(
        request: HttpServletRequest,
        received: ReceivedRequest,
    ): IngestReply {
        if (!isJson(request.contentType)) return unreadable(415, "Content-Type을 application/json으로 보내세요.")
        val input =
            try {
                val bytes = request.inputStream.readNBytes(MAX_REQUEST_BYTES + 1)
                if (bytes.size > MAX_REQUEST_BYTES) return unreadable(413, "입력 본문은 최대 1 MiB까지 받을 수 있습니다.")
                json.read(UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString())
            } catch (failure: IOException) {
                val detail = if (failure is CharacterCodingException) "본문을 UTF-8 JSON으로 보내세요." else "입력 본문을 읽지 못했습니다."
                return unreadable(400, "입력 본문을 UTF-8 JSON으로 읽지 못했습니다.", "sample", detail)
            } catch (failure: AdapterRuleViolation) {
                return unreadable(400, "루트가 객체인 올바른 JSON을 보내세요.", failure.field, failure.ingestDetail)
            }
        return submit(received, input)
    }

    private fun submit(
        received: ReceivedRequest,
        input: JsonObject,
    ): IngestReply {
        val inputSnapshot = snapshots.input(input)
        val settings = received.adapter.settings
        val values =
            try {
                ingest.prepare(settings, input)
            } catch (failure: AdapterRuleViolation) {
                return invalid(failure, inputSnapshot)
            }
        return queue(received, values, RequestBodies(inputSnapshot, snapshots.output(input, values, settings.output.columns)))
    }

    private fun queue(
        received: ReceivedRequest,
        values: JsonObject,
        bodies: RequestBodies,
    ): IngestReply =
        try {
            ingest.accept(received, values)
            IngestReply(RequestResult(202, RequestStage.QUEUE, input = bodies.input, output = bodies.output))
        } catch (failure: AdapterRuleViolation) {
            invalid(failure, bodies.input, bodies.output)
        } catch (failure: RequestProcessingFailure) {
            persistenceFailure(bodies, failure.stage)
        } catch (failure: DataAccessException) {
            persistenceFailure(bodies, RequestStage.QUEUE, failure)
        } catch (failure: TransactionException) {
            persistenceFailure(bodies, RequestStage.QUEUE, failure)
        }

    private fun invalid(
        failure: AdapterRuleViolation,
        input: RequestSnapshot,
        output: RequestSnapshot = RequestSnapshot(SnapshotKind.NONE),
    ): IngestReply {
        val field = failure.field
        val stage =
            when {
                field.startsWith("input.") -> RequestStage.SCHEMA
                field.startsWith("sequences.") -> RequestStage.TRANSFORM
                else -> RequestStage.MAPPING
            }
        val reason =
            when (stage) {
                RequestStage.SCHEMA -> "입력 필드의 누락 여부와 자료형을 확인하세요."
                RequestStage.TRANSFORM -> "변환 단계의 입력 필드, 연산과 병합 키를 확인하세요."
                else -> "출력 컬럼, 연결 대상과 매핑할 JSON 값을 확인하세요."
            }
        val safeField = field.takeIf { fieldName.matches(it) } ?: "output.columns"
        return IngestReply(RequestResult(400, stage, reason, input, output), safeField, failure.ingestDetail)
    }

    private fun unreadable(
        status: Int,
        reason: String,
        field: String? = null,
        detail: String = reason,
    ): IngestReply =
        IngestReply(
            RequestResult(status, RequestStage.INPUT, reason, RequestSnapshot(SnapshotKind.UNAVAILABLE, reason = reason)),
            field,
            detail,
        )

    private fun persistenceFailure(
        bodies: RequestBodies,
        stage: RequestStage,
        failure: RuntimeException? = null,
    ): IngestReply {
        val reason =
            when {
                stage == RequestStage.MAPPING -> "앱 DB의 출력 타입을 확인하지 못했습니다."
                failure is TransactionException -> "대기열 저장 결과를 확인하지 못했습니다."
                else -> "요청을 대기열에 저장하지 못했습니다."
            }
        return IngestReply(
            RequestResult(500, stage, reason, bodies.input, bodies.output),
            if (stage == RequestStage.MAPPING) "output.columns" else "queue",
        )
    }

    private fun isJson(contentType: String?): Boolean =
        contentType
            .orEmpty()
            .substringBefore(';')
            .trim()
            .equals("application/json", ignoreCase = true)

    private fun authorized(header: String?): Boolean {
        if (token.isNullOrBlank() || header == null || !header.startsWith("Bearer ")) return false
        return MessageDigest.isEqual(token.toByteArray(UTF_8), header.removePrefix("Bearer ").toByteArray(UTF_8))
    }

    private fun empty(
        response: HttpServletResponse,
        status: Int,
    ) {
        response.status = status
    }

    private fun writeResponse(
        response: HttpServletResponse,
        reply: IngestReply,
        id: UUID,
    ) {
        response.status = reply.result.httpStatus
        val body =
            when {
                response.status == 202 -> mapOf("id" to id)
                reply.field != null -> mapOf("field" to reply.field, "detail" to reply.detail)
                else -> return
            }
        response.contentType = "application/json"
        mapper.writeValue(response.outputStream, body)
    }

    private class IngestReply(
        val result: RequestResult,
        val field: String? = null,
        val detail: String? = result.reason,
    )

    private class RequestBodies(
        val input: RequestSnapshot,
        val output: RequestSnapshot,
    )

    private companion object {
        const val MAX_REQUEST_BYTES = 1024 * 1024
        val log = LoggerFactory.getLogger(HomelabIngestServlet::class.java)
        val fieldName = Regex("(sample|input|sequences|output)(\\.[A-Za-z0-9]+){0,8}")
    }
}

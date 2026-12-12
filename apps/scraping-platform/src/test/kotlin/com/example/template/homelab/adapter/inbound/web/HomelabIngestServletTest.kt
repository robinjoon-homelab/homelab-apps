package com.example.template.homelab.adapter.inbound.web

import ch.qos.logback.classic.Level
import com.example.template.homelab.adapterSettings
import com.example.template.homelab.application.model.ActiveIngestAdapter
import com.example.template.homelab.application.model.RequestProcessingFailure
import com.example.template.homelab.application.model.RequestStage
import com.example.template.homelab.application.port.input.IngestUseCase
import com.example.template.homelab.application.port.input.RequestHistoryUseCase
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.transaction.TransactionSystemException
import tools.jackson.databind.json.JsonMapper
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class HomelabIngestServletTest {
    private val mapper = JsonMapper.builder().build()
    private val useCase = mockk<IngestUseCase>()
    private val history = mockk<RequestHistoryUseCase>(relaxUnitFun = true)
    private val clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
    private val adapter = ActiveIngestAdapter(UUID.randomUUID(), 1, adapterSettings())
    private val token = "fixture-${UUID.randomUUID()}"
    private val servlet = HomelabIngestServlet(useCase, AdapterJson(mapper), mapper, token, history, clock)

    @Test
    fun `inactive receives 404 even for unauthenticated malformed input`() {
        every { useCase.start("lab") } returns null

        val response = ingest("multipart/form-data", "{", "")
        assertThat(response.status).isEqualTo(404)
        assertThat(response.contentAsString).isEmpty()
        assertThat(response.getHeader("X-Request-Id")).isNull()
    }

    @Test
    fun `active accepts valid JSON and reports the durable receipt id`() {
        every { useCase.start("lab") } returns adapter
        val mapped = mapOf("reading" to "d1")
        every { useCase.prepare(adapter.settings, mapOf("device" to mapOf("id" to "d1"))) } returns mapped
        justRun { useCase.accept(any(), mapped) }

        val response = ingest("application/json", """{"device":{"id":"d1"}}""", token)
        assertThat(response.status).isEqualTo(202)
        val id = UUID.fromString(response.getHeader("X-Request-Id"))
        assertThat(mapper.readTree(response.contentAsString)["id"].asString()).isEqualTo(id.toString())
    }

    @Test
    fun `active rejects duplicate JSON keys with a failure id`() {
        every { useCase.start("lab") } returns adapter
        val response = ingest("application/json", """{"value":1,"value":2}""", token)
        assertThat(response.status).isEqualTo(400)
        assertThat(response.getHeader("X-Request-Id")).isNotBlank()
        assertThat(mapper.readTree(response.contentAsString)["field"].asString()).isEqualTo("sample")
    }

    @Test
    fun `unauthorized has no observable receipt even on an active route`() {
        every { useCase.start("lab") } returns adapter
        for (authorization in listOf(null, "Bearer wrong", "Basic $token", "Bearer $token ")) {
            val response = send("{".toByteArray(), "text/plain", authorization)
            assertThat(response.status).isEqualTo(401)
            assertThat(response.contentAsString).isEmpty()
            assertThat(response.getHeader("X-Request-Id")).isNull()
        }
        val disabled = HomelabIngestServlet(useCase, AdapterJson(mapper), mapper, null, history, clock)
        assertThat(send("{}".toByteArray(), "application/json", "Bearer $token", disabled).status).isEqualTo(401)
    }

    @Test
    fun `admitted requests require JSON objects and valid UTF-8`() {
        every { useCase.start("lab") } returns adapter
        val malformed = listOf("null".toByteArray(), "[]".toByteArray(), "{} {}".toByteArray(), byteArrayOf(0xC3.toByte()))
        for (bytes in malformed) {
            val response = send(bytes, "application/json", "Bearer $token")
            assertThat(response.status).isEqualTo(400)
            assertThat(mapper.readTree(response.contentAsString)["field"].asString()).isEqualTo("sample")
            UUID.fromString(response.getHeader("X-Request-Id"))
        }
        val unsupported = ingest("text/plain", "{}", token)
        assertThat(unsupported.status).isEqualTo(415)
        assertThat(unsupported.contentAsString).isEmpty()
        UUID.fromString(unsupported.getHeader("X-Request-Id"))
    }

    @Test
    fun `the one MiB UTF-8 boundary accepts the last byte and rejects the next`() {
        every { useCase.start("lab") } returns adapter
        every { useCase.prepare(any(), any()) } returns mapOf("device_id" to "기기")
        justRun { useCase.accept(any(), any()) }
        val body = """{"device":{"id":"기기"}}"""
        val exact = body + " ".repeat(1024 * 1024 - body.toByteArray().size)
        val accepted = ingest("application/json; charset=UTF-8", exact, token)
        val oversized = ingest("application/json", "$exact ", token)
        assertThat(accepted.status).isEqualTo(202)
        assertThat(oversized.status).isEqualTo(413)
        assertThat(oversized.contentAsString).isEmpty()
        val id = UUID.fromString(oversized.getHeader("X-Request-Id"))
        assertThat(id.toString()).isNotEqualTo(accepted.getHeader("X-Request-Id"))
    }

    @Test
    @ResourceLock(Resources.GLOBAL)
    fun `route check failure logs the failure type at WARN with no input credentials or receipt`() {
        val secret = "fixture-${UUID.randomUUID()}"
        val failure = DataAccessResourceFailureException(secret)
        every { useCase.start("lab") } throws failure
        val (response, events) =
            captureRequest(HomelabIngestServlet::class.java, Level.WARN) {
                ingest("application/json", """{"password":"$secret"}""", token)
            }
        assertThat(response.status).isEqualTo(500)
        assertThat(response.contentAsString).isEmpty()
        assertThat(response.getHeader("X-Request-Id")).isNull()
        assertThat(
            events.any {
                it.loggerName == HomelabIngestServlet::class.java.name && it.level == Level.WARN &&
                    failure.javaClass.simpleName in it.formattedMessage
            },
        ).isTrue()
        assertPrivate(response, events, token, secret)
    }

    @Test
    @ResourceLock(Resources.GLOBAL)
    fun `admitted invalid requests have ids and safe HTTP errors`() {
        val secret = "fixture-${UUID.randomUUID()}"
        every { useCase.start("lab") } returns adapter
        every { useCase.prepare(any(), any()) } throws
            AdapterRuleViolation("sequences.0.0.path", secret, ingestDetail = "병합 키가 앞 시퀀스와 겹칩니다.")
        val invalid = admittedFailure(secret)
        assertThat(invalid.status).isEqualTo(400)
        assertThat(invalid.contentAsString).contains("sequences.0.0.path", "병합 키가 앞 시퀀스와 겹칩니다.")

        every { useCase.prepare(any(), any()) } returns mapOf("reading" to 7)
        every { useCase.accept(any(), any()) } throws RequestProcessingFailure(RequestStage.QUEUE, IllegalStateException(secret))
        val queue = admittedFailure(secret)
        assertThat(queue.status).isEqualTo(500)
        assertThat(queue.contentAsString).contains("대기열", "queue")

        every { useCase.accept(any(), any()) } throws RequestProcessingFailure(RequestStage.MAPPING, IllegalStateException(secret))
        val mapping = admittedFailure(secret)
        assertThat(mapping.status).isEqualTo(500)
        assertThat(mapping.contentAsString).contains("output.columns", "출력 타입")

        every { useCase.accept(any(), any()) } throws TransactionSystemException(secret)
        val unknown = admittedFailure(secret)
        assertThat(unknown.status).isEqualTo(500)
        assertThat(unknown.contentAsString).contains("queue", "저장 결과를 확인하지 못했습니다")
    }

    private fun admittedFailure(secret: String): MockHttpServletResponse {
        val (response, events) =
            captureRequest(HomelabIngestServlet::class.java, Level.TRACE) {
                ingest("application/json", """{"password":"$secret"}""", token)
            }
        UUID.fromString(response.getHeader("X-Request-Id"))
        assertPrivate(response, events, token, secret)
        return response
    }

    private fun ingest(
        mediaType: String,
        body: String,
        token: String,
    ): MockHttpServletResponse = send(body.toByteArray(), mediaType, "Bearer $token")

    private fun send(
        body: ByteArray,
        mediaType: String,
        authorization: String?,
        receiver: HomelabIngestServlet = servlet,
    ): MockHttpServletResponse {
        val request = MockHttpServletRequest("POST", "/ingest/lab")
        request.pathInfo = "/lab"
        request.contentType = mediaType
        request.setContent(body)
        if (authorization != null) request.addHeader("Authorization", authorization)
        val response = MockHttpServletResponse()
        receiver.service(request, response)
        return response
    }
}

package com.example.template.homelab.adapter.inbound.web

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
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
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
    private val servlet = HomelabIngestServlet(useCase, AdapterJson(mapper), mapper, "test-token", history, clock)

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

        val response = ingest("application/json", """{"device":{"id":"d1"}}""", "test-token")
        assertThat(response.status).isEqualTo(202)
        val id = UUID.fromString(response.getHeader("X-Request-Id"))
        assertThat(mapper.readTree(response.contentAsString)["id"].asString()).isEqualTo(id.toString())
    }

    @Test
    fun `active rejects duplicate JSON keys with a failure id`() {
        every { useCase.start("lab") } returns adapter
        val response = ingest("application/json", """{"value":1,"value":2}""", "test-token")
        assertThat(response.status).isEqualTo(400)
        assertThat(response.getHeader("X-Request-Id")).isNotBlank()
        assertThat(mapper.readTree(response.contentAsString)["field"].asString()).isEqualTo("sample")
    }

    @Test
    fun `unauthorized has no observable receipt even on an active route`() {
        every { useCase.start("lab") } returns adapter
        val response = ingest("application/json", "{}", "wrong")
        assertThat(response.status).isEqualTo(401)
        assertThat(response.getHeader("X-Request-Id")).isNull()
    }

    @Test
    fun `admitted invalid requests have ids and safe HTTP errors`() {
        every { useCase.start("lab") } returns adapter
        every { useCase.prepare(any(), any()) } throws
            AdapterRuleViolation("sequences.0.0.path", "fixture-private-value", ingestDetail = "병합 키가 앞 시퀀스와 겹칩니다.")
        val invalid = ingest("application/json", "{}", "test-token")
        assertThat(invalid.status).isEqualTo(400)
        assertThat(invalid.getHeader("X-Request-Id")).isNotBlank()
        assertThat(invalid.contentAsString).contains("sequences.0.0.path", "병합 키가 앞 시퀀스와 겹칩니다.").doesNotContain("fixture-private-value")

        every { useCase.prepare(any(), any()) } returns mapOf("reading" to 7)
        every { useCase.accept(any(), any()) } throws RequestProcessingFailure(RequestStage.QUEUE)
        val unavailable = ingest("application/json", "{}", "test-token")
        assertThat(unavailable.status).isEqualTo(500)
        assertThat(unavailable.getHeader("X-Request-Id")).isNotBlank()
        assertThat(unavailable.contentAsString).contains("대기열")
    }

    private fun ingest(
        mediaType: String,
        body: String,
        token: String,
    ): MockHttpServletResponse {
        val request = MockHttpServletRequest("POST", "/ingest/lab")
        request.pathInfo = "/lab"
        request.contentType = mediaType
        request.setContent(body.toByteArray())
        request.addHeader("Authorization", "Bearer $token")
        val response = MockHttpServletResponse()
        servlet.service(request, response)
        return response
    }
}

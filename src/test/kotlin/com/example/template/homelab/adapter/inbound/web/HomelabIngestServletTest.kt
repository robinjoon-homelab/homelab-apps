package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.adapterSettings
import com.example.template.homelab.application.port.input.IngestUseCase
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

class HomelabIngestServletTest {
    private val mapper = JsonMapper.builder().build()
    private val useCase = mockk<IngestUseCase>()
    private val servlet = HomelabIngestServlet(useCase, AdapterJson(mapper), mapper, "test-token")

    @Test
    fun `inactive receives 404 even for unauthenticated malformed input`() {
        every { useCase.start("lab") } returns null

        val response = ingest("multipart/form-data", "{", "")
        assertThat(response.status).isEqualTo(404)
        assertThat(response.contentAsString).isEmpty()
    }

    @Test
    fun `active accepts valid JSON and reports the durable receipt id`() {
        val settings = adapterSettings()
        val id = UUID.randomUUID()
        every { useCase.start("lab") } returns settings
        every { useCase.accept(settings, mapOf("device" to mapOf("id" to "d1"))) } returns id

        val response = ingest("application/json", """{"device":{"id":"d1"}}""", "test-token")
        assertThat(response.status).isEqualTo(202)
        assertThat(mapper.readTree(response.contentAsString)["id"].asString()).isEqualTo(id.toString())
    }

    @Test
    fun `active rejects duplicate JSON keys without a receipt`() {
        every { useCase.start("lab") } returns adapterSettings()
        val response = ingest("application/json", """{"value":1,"value":2}""", "test-token")
        assertThat(response.status).isEqualTo(400)
        assertThat(mapper.readTree(response.contentAsString)["field"].asString()).isEqualTo("sample")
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

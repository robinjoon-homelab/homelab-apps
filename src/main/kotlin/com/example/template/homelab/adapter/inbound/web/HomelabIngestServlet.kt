package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.application.port.input.IngestUseCase
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import jakarta.servlet.http.HttpServlet
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import tools.jackson.databind.ObjectMapper
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest

class HomelabIngestServlet(
    private val ingest: IngestUseCase,
    private val json: AdapterJson,
    private val mapper: ObjectMapper,
    private val token: String?,
) : HttpServlet() {
    override fun doPost(
        request: HttpServletRequest,
        response: HttpServletResponse,
    ) {
        val slug = request.pathInfo?.removePrefix("/") ?: return empty(response, 404)
        val settings = ingest.start(slug) ?: return empty(response, 404)
        if (!authorized(request.getHeader("Authorization"))) return empty(response, 401)
        if (!request.contentType
                .orEmpty()
                .substringBefore(';')
                .trim()
                .equals("application/json", ignoreCase = true)
        ) {
            return empty(response, 415)
        }
        val bytes = request.inputStream.readNBytes(MAX_REQUEST_BYTES + 1)
        if (bytes.size > MAX_REQUEST_BYTES) return empty(response, 413)
        try {
            val input = json.read(decode(bytes))
            val id = ingest.accept(settings, input)
            respond(response, 202, mapOf("id" to id))
        } catch (failure: AdapterRuleViolation) {
            respond(response, 400, mapOf("field" to failure.field, "detail" to failure.message))
        }
    }

    private fun authorized(header: String?): Boolean {
        if (token.isNullOrBlank() || header == null || !header.startsWith("Bearer ")) return false
        return MessageDigest.isEqual(token.toByteArray(UTF_8), header.removePrefix("Bearer ").toByteArray(UTF_8))
    }

    private fun decode(bytes: ByteArray): String =
        try {
            UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (failure: CharacterCodingException) {
            throw AdapterRuleViolation("sample", "본문을 UTF-8 JSON으로 보내세요.", failure)
        }

    private fun empty(
        response: HttpServletResponse,
        status: Int,
    ) {
        response.status = status
    }

    private fun respond(
        response: HttpServletResponse,
        status: Int,
        body: Map<String, Any?>,
    ) {
        response.status = status
        response.contentType = "application/json"
        mapper.writeValue(response.outputStream, body)
    }

    private companion object {
        const val MAX_REQUEST_BYTES = 1024 * 1024
    }
}

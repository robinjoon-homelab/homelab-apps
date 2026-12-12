package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.adapterSettings
import com.example.template.homelab.application.model.ActiveIngestAdapter
import com.example.template.homelab.application.model.RequestProcessingFailure
import com.example.template.homelab.application.model.RequestStage
import com.example.template.homelab.application.port.input.IngestUseCase
import com.example.template.support.web.documented
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import jakarta.servlet.Filter
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.restdocs.RestDocumentationContextProvider
import org.springframework.restdocs.RestDocumentationExtension
import org.springframework.restdocs.headers.HeaderDocumentation.headerWithName
import org.springframework.restdocs.headers.HeaderDocumentation.requestHeaders
import org.springframework.restdocs.headers.HeaderDocumentation.responseHeaders
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.restdocs.request.RequestDocumentation.pathParameters
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder
import tools.jackson.databind.json.JsonMapper
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@ExtendWith(RestDocumentationExtension::class)
class HomelabIngestApiDocumentationTest {
    private val ingest = mockk<IngestUseCase>()
    private val mapper = JsonMapper.builder().build()
    private val servlet =
        HomelabIngestServlet(
            ingest,
            AdapterJson(mapper),
            mapper,
            "<token>",
            mockk(relaxUnitFun = true),
            Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
        )

    // /ingest/* is a standalone servlet. Dispatch to it directly while REST Docs captures the request and response.
    private fun mvc(context: RestDocumentationContextProvider) =
        MockMvcBuilders
            .standaloneSetup()
            .addFilters<StandaloneMockMvcBuilder>(Filter { request, response, _ -> servlet.service(request, response) })
            .apply<StandaloneMockMvcBuilder>(
                documentationConfiguration(context)
                    .uris()
                    .withScheme("https")
                    .withHost("api.example.com")
                    .withPort(443),
            ).build()

    @Test
    fun `authenticated submission returns the same UUID in the receipt and header`(context: RestDocumentationContextProvider) {
        val values = mapOf("device_id" to "d1")
        every { ingest.prepare(any(), any()) } returns values
        justRun { ingest.accept(any(), values) }
        val response =
            submit(context, """{"device":{"id":"d1"}}""")
                .andExpect(status().isAccepted)
                .andDo(
                    documented(
                        "homelab-ingest",
                        pathParameters(parameterWithName("slug").description("활성 어댑터의 수신 경로")),
                        requestHeaders(headerWithName("Authorization").description("Bearer 송신 토큰. 예시는 자리 표시자입니다.")),
                        responseHeaders(headerWithName("X-Request-Id").description("인증과 활성 경로 확인 후 부여한 요청 UUID")),
                        responseFields(fieldWithPath("id").description("대기열 접수 ID. X-Request-Id와 같습니다.")),
                    ),
                ).andReturn()
                .response
        val id = UUID.fromString(response.getHeader("X-Request-Id"))
        assertThat(mapper.readTree(response.contentAsString)["id"].asString()).isEqualTo(id.toString())
    }

    @Test
    fun `non-object input returns a field error with a request id`(context: RestDocumentationContextProvider) {
        submit(context, "[]")
            .andExpect(status().isBadRequest)
            .andDo(
                documented(
                    "homelab-ingest-invalid",
                    responseHeaders(headerWithName("X-Request-Id").description("실패한 요청 UUID")),
                    responseFields(
                        fieldWithPath("field").description("수정할 입력, 변환 또는 매핑 위치"),
                        fieldWithPath("detail").description("거절 사유"),
                    ),
                ),
            )
    }

    @Test
    fun `a queue failure reports a request id and no receipt body`(context: RestDocumentationContextProvider) {
        every { ingest.prepare(any(), any()) } returns mapOf("device_id" to "d1")
        every { ingest.accept(any(), any()) } throws RequestProcessingFailure(RequestStage.QUEUE)
        submit(context, """{"device":{"id":"d1"}}""")
            .andExpect(status().isInternalServerError)
            .andDo(
                documented(
                    "homelab-ingest-failed",
                    responseHeaders(headerWithName("X-Request-Id").description("실패한 요청 UUID")),
                    responseFields(
                        fieldWithPath("field").description("타입 검사 또는 대기열 저장 위치"),
                        fieldWithPath("detail").description("서버에서 확인한 실패 사유"),
                    ),
                ),
            )
    }

    private fun submit(
        context: RestDocumentationContextProvider,
        body: String,
    ): ResultActions {
        every { ingest.start("lab") } returns ActiveIngestAdapter(UUID.randomUUID(), 1, adapterSettings())
        return mvc(context).perform(
            post("/ingest/{slug}", "lab")
                .servletPath("/ingest")
                .header("Authorization", "Bearer <token>")
                .contentType("application/json")
                .content(body),
        )
    }
}

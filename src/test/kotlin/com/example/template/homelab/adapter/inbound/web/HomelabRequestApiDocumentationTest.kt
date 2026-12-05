package com.example.template.homelab.adapter.inbound.web

import com.example.template.adapter.inbound.web.UiNotFoundExceptionHandler
import com.example.template.homelab.application.model.RequestDetail
import com.example.template.homelab.application.model.RequestFilter
import com.example.template.homelab.application.model.RequestPage
import com.example.template.homelab.application.model.RequestSnapshot
import com.example.template.homelab.application.model.RequestStage
import com.example.template.homelab.application.model.RequestStatus
import com.example.template.homelab.application.model.RequestSummary
import com.example.template.homelab.application.model.RequestTarget
import com.example.template.homelab.application.model.SnapshotKind
import com.example.template.homelab.application.port.input.RequestHistoryUseCase
import com.example.template.homelab.domain.adapter.OutputSource
import com.example.template.support.web.RestDocsWebTest
import com.example.template.support.web.documented
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.restdocs.payload.PayloadDocumentation.subsectionWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.restdocs.request.RequestDocumentation.pathParameters
import org.springframework.restdocs.request.RequestDocumentation.queryParameters
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID

class HomelabRequestApiDocumentationTest : RestDocsWebTest() {
    private val history = mockk<RequestHistoryUseCase>()
    private val mvc = restDocsMockMvc(HomelabRequestController(history), UiNotFoundExceptionHandler())
    private val id = UUID.fromString("8b10d230-6c61-4999-876d-beab2fd16108")
    private val adapterId = UUID.fromString("12f16dbf-89bb-4982-95c7-3d766187acdf")
    private val summary =
        RequestSummary(
            id,
            "2026-12-05T10:00:00Z",
            adapterId,
            "장비 상태 수집",
            "telemetry",
            3,
            202,
            RequestStatus.STORED,
            RequestStage.STORAGE,
            null,
        )

    @Test
    fun `filter selects a page of metadata without body snapshots`() {
        every { history.list(RequestFilter(adapterId, RequestStatus.STORED, 1, 20)) } returns RequestPage(listOf(summary), 1, 20, 1)
        mvc
            .perform(get("/admin/requests/data?adapterId={adapterId}&status=STORED&page=1&size=20", adapterId))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items[0].id").value(id.toString()))
            .andExpect(jsonPath("$.items[0].input").doesNotExist())
            .andDo(
                documented(
                    "homelab-request-list",
                    queryParameters(
                        parameterWithName("adapterId").optional().description("어댑터 UUID"),
                        parameterWithName("status").optional().description("PENDING, RETRYING, STORED, FAILED 중 하나"),
                        parameterWithName("page").optional().description("1부터 시작하는 페이지 번호. 기본값 1"),
                        parameterWithName("size").optional().description("1~100 범위의 페이지 크기. 기본값 20"),
                    ),
                    responseFields(
                        subsectionWithPath("items").description("수신 시각 최신순 요청 요약"),
                        fieldWithPath("page").description("현재 페이지"),
                        fieldWithPath("size").description("페이지 크기"),
                        fieldWithPath("total").description("보관 범위에서 필터가 일치하는 요청 수"),
                    ),
                ),
            )
    }

    @Test
    fun `detail returns snapshots and an output target without credentials`() {
        val sample = RequestSnapshot(SnapshotKind.JSON, """{"value":42,"apiKey":"***"}""")
        val target = RequestTarget(OutputSource.APP_DB, null, "adapter_output", "telemetry")
        every { history.find(id) } returns RequestDetail(summary, target, sample, sample)

        mvc
            .perform(get("/admin/requests/data/{id}", id))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.summary.httpStatus").value(202))
            .andExpect(jsonPath("$.summary.status").value("STORED"))
            .andExpect(jsonPath("$.input.kind").value("JSON"))
            .andExpect(jsonPath("$.target.connection").doesNotExist())
            .andDo(
                documented(
                    "homelab-request-detail",
                    pathParameters(parameterWithName("id").description("수신 시 부여한 요청 UUID")),
                    responseFields(
                        subsectionWithPath("summary").description("수신 시각과 어댑터·버전, 수신 응답과 처리 상태·단계·사유"),
                        subsectionWithPath("target").description("실행 당시의 출력 종류, 외부 DB 이름, 스키마와 테이블"),
                        subsectionWithPath("input").description("마스킹한 입력 JSON 문자열 또는 생략 사유"),
                        subsectionWithPath("output").description("마스킹한 전송값 또는 기록 예정값 JSON 문자열"),
                    ),
                ),
            )
    }

    @Test
    fun `evicted request responds with 404 and invalid page responds with 400`() {
        every { history.find(id) } returns null
        mvc.perform(get("/admin/requests/data/{id}", id)).andExpect(status().isNotFound)
        mvc.perform(get("/admin/requests/data").param("page", "0")).andExpect(status().isBadRequest)
    }
}

package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.adapterSettings
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.support.web.RestDocsWebTest
import com.example.template.support.web.documented
import com.example.template.support.web.problemFields
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.requestFields
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.restdocs.payload.PayloadDocumentation.subsectionWithPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.UUID

class HomelabAdapterApiDocumentationTest : RestDocsWebTest() {
    private val mapper = JsonMapper.builder().findAndAddModules().build()
    private val useCase = mockk<AdapterUseCase>()
    private val mvc = restDocsMockMvc(HomelabAdapterController(useCase, AdapterJson(mapper)), HomelabAdapterExceptionHandler())

    @Test
    fun `create returns the committed inactive version`() {
        val settings = adapterSettings()
        every { useCase.create(settings) } returns HomelabAdapter.create(UUID.randomUUID(), settings, Instant.EPOCH)
        mvc
            .perform(post("/admin/adapters/data").contentType(APPLICATION_JSON).content(mapper.writeValueAsString(settings)))
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.active").value(false))
            .andExpect(jsonPath("$.current.number").value(1))
            .andDo(
                documented(
                    "homelab-create",
                    requestFields(
                        fieldWithPath("name").description("어댑터 이름"),
                        fieldWithPath("slug").description("/ingest/ 아래의 고유 수신 경로"),
                        subsectionWithPath("input").description("필드 경로, 자료형, 필수 여부"),
                        subsectionWithPath("sequences").description("처리기 1~3개를 포함하는 독립 시퀀스 배열"),
                        subsectionWithPath("output").description("PostgreSQL 연결 비밀 참조, 대상 스키마·테이블과 매핑"),
                    ),
                    responseFields(
                        fieldWithPath("id").description("어댑터 UUID"),
                        fieldWithPath("active").description("현재 실행 상태"),
                        subsectionWithPath("current").description("현재 설정과 버전"),
                        subsectionWithPath("versions").description("현재를 포함한 최근 최대 5개 설정 버전"),
                    ),
                ),
            )
    }

    @Test
    fun `preview identifies malformed JSON without returning output`() {
        val preview = AdapterPreview(adapterSettings(), """{"device":{},}""", false)
        mvc
            .perform(post("/admin/adapters/data/preview").contentType(APPLICATION_JSON).content(mapper.writeValueAsString(preview)))
            .andExpect(status().isUnprocessableContent)
            .andExpect(jsonPath("$.field").value("sample"))
            .andDo(
                documented(
                    "homelab-invalid-preview",
                    requestFields(
                        subsectionWithPath("settings").description("미저장 편집 설정"),
                        fieldWithPath("sample").description("원본 JSON 텍스트"),
                        fieldWithPath("includeOutput").description("true이면 병합 결과로 컬럼 매핑도 계산"),
                    ),
                    responseFields(*problemFields(), fieldWithPath("field").description("수정할 필드 경로")),
                ),
            )
    }
}

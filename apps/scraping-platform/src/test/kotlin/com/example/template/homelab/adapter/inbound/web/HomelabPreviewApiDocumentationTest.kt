package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.ReadingSample
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.JsonObject
import com.example.template.homelab.domain.adapter.Processor
import com.example.template.homelab.domain.adapter.ProcessorKind
import com.example.template.support.web.RestDocsWebTest
import com.example.template.support.web.documented
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper

class HomelabPreviewApiDocumentationTest : RestDocsWebTest() {
    private val mapper = JsonMapper.builder().findAndAddModules().build()
    private val json = AdapterJson(mapper)
    private val mvc = restDocsMockMvc(HomelabAdapterController(mockk<AdapterUseCase>(), json), HomelabAdapterExceptionHandler())

    @Test
    fun `output preview maps original and converted readings without requiring external credentials`() {
        val settings = ReadingSample.settings
        val draft = settings.copy(output = settings.output.copy(connection = null))
        val result =
            preview(draft)
                .andExpect(status().isOk)
                .andDo(
                    documented(
                        "homelab-preview",
                        responseFields(fieldWithPath("json").description("입력 원본과 변환 결과에서 매핑한 행의 JSON 문자열")),
                    ),
                ).andReturn()
                .response
        assertThat(json.read(mapper.readTree(result.contentAsString)["json"].asString()))
            .containsExactlyInAnyOrderEntriesOf(ReadingSample.mapped)
    }

    @Test
    fun `transform-only preview allows unfinished mapping but output preview rejects it`() {
        val result = preview(ReadingSample.missingColumn, includeOutput = false).andExpect(status().isOk).andReturn().response
        assertThat(json.read(mapper.readTree(result.contentAsString)["json"].asString()))
            .containsExactlyInAnyOrderEntriesOf(ReadingSample.transformed)
        preview(ReadingSample.missingColumn)
            .andExpect(status().isUnprocessableContent)
            .andExpect(jsonPath("$.field").value("output.columns.0.path"))
            .andExpect(jsonPath("$.json").doesNotExist())
    }

    @Test
    fun `sample errors identify the same schema and conversion fields as ingestion`() {
        preview(ReadingSample.settings, emptyMap())
            .andExpect(status().isUnprocessableContent)
            .andExpect(jsonPath("$.field").value("input.0.path"))
            .andExpect(jsonPath("$.json").doesNotExist())
        preview(ReadingSample.settings, mapOf("device" to mapOf("id" to "invalid")))
            .andExpect(status().isUnprocessableContent)
            .andExpect(jsonPath("$.field").value("sequences.0.1.argument"))
            .andExpect(jsonPath("$.json").doesNotExist())
    }

    @Test
    fun `a failed row leaves independent previews available but prevents a merged result`() {
        val remove = Processor(ProcessorKind.REMOVE, "device")
        val extract = Processor(ProcessorKind.EXTRACT, "device")
        val draft = ReadingSample.settings.copy(sequences = listOf(listOf(remove, extract), listOf(extract)))
        val sample = mapper.writeValueAsString(ReadingSample.input)
        mvc
            .perform(
                post("/admin/adapters/data/preview/steps")
                    .contentType(APPLICATION_JSON)
                    .content(mapper.writeValueAsString(AdapterPreview(draft, sample, false))),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$[0][0].json").isString)
            .andExpect(jsonPath("$[0][1].error").isString)
            .andExpect(jsonPath("$[1][0].json").isString)
            .andDo(documented("homelab-preview-steps"))
        preview(draft, includeOutput = false)
            .andExpect(status().isUnprocessableContent)
            .andExpect(jsonPath("$.field").value("sequences.0.1.path"))
            .andExpect(jsonPath("$.json").doesNotExist())
    }

    private fun preview(
        settings: AdapterSettings,
        input: JsonObject = ReadingSample.input,
        includeOutput: Boolean = true,
    ) = mvc.perform(
        post("/admin/adapters/data/preview")
            .contentType(APPLICATION_JSON)
            .content(mapper.writeValueAsString(AdapterPreview(settings, mapper.writeValueAsString(input), includeOutput))),
    )
}

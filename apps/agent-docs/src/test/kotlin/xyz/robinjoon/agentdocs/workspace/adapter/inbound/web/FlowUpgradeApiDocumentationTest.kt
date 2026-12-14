package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.relaxedResponseFields
import org.springframework.restdocs.payload.PayloadDocumentation.requestFields
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import xyz.robinjoon.agentdocs.support.web.RestDocsWebTest
import xyz.robinjoon.agentdocs.support.web.documented
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentView
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentWrite
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentQueryUseCase
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentUseCase
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowRules
import xyz.robinjoon.agentdocs.workspace.domain.document.LegacyFlowUpgrade

class FlowUpgradeApiDocumentationTest : RestDocsWebTest() {
    private val documents = mockk<DocumentUseCase>()
    private val queries = mockk<DocumentQueryUseCase>()
    private val mvc = restDocsMockMvc(FlowUpgradeController(documents, mockk(relaxed = true), queries), WorkspaceExceptionHandler())

    @Test
    fun `preview projects legacy blocks without writing a version or selecting a theme`() {
        val source = WebFixtures.document()
        val blocks = FlowRules.initial("phone", "M")
        val doc = Document.create(source.id, source.header.copy(type = "flow"), blocks, WebFixtures.at)
        every { queries.open(any(), doc.id) } returns DocumentView(doc, WebFixtures.space, emptyList())
        val path = "/api/documents/{id}/flow-design/preview"
        mvc.perform(get(path, doc.id)).andExpect(status().isUnauthorized)
        mvc
            .perform(get(path, doc.id).principal(WebFixtures.owner))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.version").value(doc.version))
            .andExpect(jsonPath("$.blocks[0].id").value(blocks.first().id.value))
            .andExpect(jsonPath("$.blocks[0].design.modelVersion").value(4))
            .andExpect(jsonPath("$.blocks[0].design.theme").doesNotExist())
            .andExpect(jsonPath("$.blocks[17].id").value(blocks.last().id.value))
            .andDo(
                documented(
                    "flow-design-preview",
                    relaxedResponseFields(
                        fieldWithPath("version").description("미리보기를 만든 원본 문서 버전"),
                        org.springframework.restdocs.payload.PayloadDocumentation
                            .subsectionWithPath("blocks")
                            .description("저장하지 않은 v4 블록"),
                    ),
                ),
            )
        every { queries.open(any(), doc.id) } returns DocumentView(source, WebFixtures.space, emptyList())
        mvc.perform(get(path, doc.id).principal(WebFixtures.owner)).andExpect(status().isBadRequest)
    }

    @Test
    fun `legacy document upgrade returns fresh version and preserved block ids`() {
        val source = WebFixtures.document()
        val converted = LegacyFlowUpgrade.convert(FlowRules.initial("phone", "M"))
        val doc = Document.create(source.id, source.header.copy(type = "flow"), converted, WebFixtures.at)
        every { documents.upgradeFlow(any(), doc.id, 5) } returns DocumentWrite(doc, doc.revision, converted.map { it.id }, false, false)
        mvc
            .perform(
                post("/api/documents/{id}/flow-design/upgrade", doc.id)
                    .principal(WebFixtures.owner)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"baseVersion":5,"opId":"upgrade-flow"}"""),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.documentId").value(doc.id.toString()))
            .andExpect(jsonPath("$.blocks[0].id").value(converted.first().id.value))
            .andDo(
                documented(
                    "flow-design-upgrade",
                    requestFields(
                        fieldWithPath("baseVersion").description("읽을 때의 문서 버전"),
                        fieldWithPath("opId").description("재시도 키").optional(),
                    ),
                    relaxedResponseFields(
                        fieldWithPath("version").description("변환 결과의 문서 버전"),
                        fieldWithPath("unchanged").description("이미 변환된 문서인지 여부"),
                    ),
                ),
            )
    }

    @Test
    fun `upgrade requires an integer base version`() {
        mvc
            .perform(
                post("/api/documents/{id}/flow-design/upgrade", WebFixtures.documentId)
                    .principal(WebFixtures.owner)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"baseVersion":"1"}"""),
            ).andExpect(status().isBadRequest)
    }
}

package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.requestFields
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import xyz.robinjoon.agentdocs.support.web.RestDocsWebTest
import xyz.robinjoon.agentdocs.support.web.documented
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentPlacement
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentView
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentWrite
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentCreationUseCase
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentQueryUseCase
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentPath

class ConfiguredDocumentApiDocumentationTest : RestDocsWebTest() {
    private val creation = mockk<DocumentCreationUseCase>()
    private val queries = mockk<DocumentQueryUseCase>()
    private val mvc = restDocsMockMvc(DocumentController(mockk(), queries, mockk(), creation), WorkspaceExceptionHandler())
    private val document = WebFixtures.document()
    private val space = WebFixtures.space

    @Test
    fun `create a document below a parent path the server names`() {
        every { queries.open(any(), document.id) } returns DocumentView(document, space, emptyList())
        val placement = DocumentPlacement(null, DocumentPath("payments"), null)
        every { creation.create(any(), space.slug, match { it.placement == placement }) } returns
            DocumentWrite(document, document.revision, emptyList(), false, false)

        mvc
            .perform(
                post("/api/spaces/{slug}/documents", space.slug.value)
                    .principal(WebFixtures.owner)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"type":"flow","parentPath":"payments","opId":"create"}"""),
            ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.id").value(document.id.toString()))
            .andDo(
                documented(
                    "document-create-configured",
                    requestFields(
                        fieldWithPath("type").description("flow").optional(),
                        fieldWithPath("parentPath").description("이 경로 아래에서 비어 있는 경로를 서버가 정한다. 그 자리에 문서가 없어도 된다"),
                        fieldWithPath("title").description("제목. 빠지면 '제목 없는 문서'").type(JsonFieldType.STRING).optional(),
                        fieldWithPath("opId").description("멱등 키").type(JsonFieldType.STRING).optional(),
                    ),
                ),
            )
    }
}

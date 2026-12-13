package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import org.hamcrest.Matchers.hasItems
import org.junit.jupiter.api.Test
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.restdocs.payload.PayloadDocumentation.subsectionWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.restdocs.request.RequestDocumentation.queryParameters
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import xyz.robinjoon.agentdocs.config.FlowDesignToolsConfig
import xyz.robinjoon.agentdocs.support.web.RestDocsWebTest
import xyz.robinjoon.agentdocs.support.web.documented

class DesignSystemsApiDocumentationTest : RestDocsWebTest() {
    private val systems = FlowDesignToolsConfig().designSystems()
    private val mvc = restDocsMockMvc(DesignSystemsController(systems), WorkspaceExceptionHandler())
    private val path = "/api/design-systems"
    private val homelab = "$path?systemId=homelab&version=0.2.0"

    @Test
    fun `authenticated callers can discover installed systems and versions without opening a document`() {
        mvc.perform(get(path)).andExpect(status().isUnauthorized)
        mvc
            .perform(get(path).principal(WebFixtures.agent))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.systems[*].id", hasItems("homelab", "minimal")))
            .andDo(
                documented(
                    "design-systems",
                    responseFields(
                        subsectionWithPath("default").description("기본 디자인 시스템의 id와 version"),
                        subsectionWithPath("systems").description("설치한 버전별 id, version, 표시명(label), 패키지 이름(name), 배포 명세 해시(sha256)"),
                    ),
                ),
            )
        mvc
            .perform(get("$path?systemId=minimal&version=0.1.0").principal(WebFixtures.agent))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.systemId").value("minimal"))
            .andExpect(jsonPath("$.version").value("0.1.0"))
            .andExpect(jsonPath("$.components").isNotEmpty)
    }

    @Test
    fun `the selected component retains its Korean labels and machine values`() {
        mvc
            .perform(get("$homelab&component=wa-button").principal(WebFixtures.agent))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.systemId").value("homelab"))
            .andExpect(jsonPath("$.version").value("0.2.0"))
            .andExpect(jsonPath("$.components.wa-input").doesNotExist())
            .andExpect(jsonPath("$.components.wa-button.label").value("버튼"))
            .andExpect(jsonPath("$.components.wa-button.content").value("text"))
            .andExpect(jsonPath("$.components.wa-button.props.variant.options[*].value", hasItems("brand")))
            .andExpect(jsonPath("$.components.wa-button.props.variant.options[*].label", hasItems("브랜드")))
            .andDo(
                documented(
                    "design-system-component",
                    queryParameters(
                        parameterWithName("systemId").optional().description("목록에서 고른 id. version과 함께 지정한다"),
                        parameterWithName("version").optional().description("지정한 시스템에 설치된 정확한 버전"),
                        parameterWithName("component").optional().description("해당 버전의 부품 키. 생략하면 모든 부품을 돌려준다"),
                    ),
                    responseFields(
                        fieldWithPath("systemId").description("디자인 시스템 ID"),
                        fieldWithPath("version").description("선택한 버전"),
                        fieldWithPath("label").description("디자인 시스템 표시명"),
                        fieldWithPath("name").description("디자인 시스템 이름"),
                        subsectionWithPath("components").description("부품 키별 한글 표시명, 허용한 내용(content), 속성 형식과 선택지(props)"),
                    ),
                ),
            )
    }

    @Test
    fun `partial selections and unregistered combinations are rejected without fallback`() {
        val invalid =
            listOf(
                "$path?component=wa-button",
                "$path?systemId=homelab",
                "$path?version=0.2.0",
                "$path?systemId=homelab&version=999.0.0",
                "$homelab&component=unknown",
            )
        for (url in invalid) {
            mvc
                .perform(get(url).principal(WebFixtures.agent))
                .andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.code").value("invalid"))
        }
    }
}

package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.hasItems
import org.junit.jupiter.api.Test
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.restdocs.payload.PayloadDocumentation.subsectionWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.restdocs.request.RequestDocumentation.queryParameters
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.agentdocs.config.FlowDesignToolsConfig
import xyz.robinjoon.agentdocs.support.web.RestDocsWebTest
import xyz.robinjoon.agentdocs.support.web.documented

class DesignSystemsApiDocumentationTest : RestDocsWebTest() {
    private val systems = FlowDesignToolsConfig().designSystems()
    private val mvc = restDocsMockMvc(DesignSystemsController(systems), WorkspaceExceptionHandler())
    private val path = "/api/design-systems"
    private val homelab = "$path?systemId=homelab&version=0.4.0"
    private val minimal = "$path?systemId=minimal&version=0.3.0"

    @Test
    fun `authenticated callers can discover installed systems and versions without opening a document`() {
        mvc.perform(get(path)).andExpect(status().isUnauthorized)
        mvc
            .perform(get(path).principal(WebFixtures.agent))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.systems[*].id", hasItems("homelab", "minimal")))
            .andExpect(jsonPath("$.default.version").value("0.2.0"))
            .andExpect(jsonPath("$.documentTheme.id").value("homelab"))
            .andExpect(jsonPath("$.documentTheme.version").value("0.4.0"))
            .andExpect(jsonPath("$.themes[?(@.systemId == 'homelab')].version", hasItems("0.4.0")))
            .andExpect(jsonPath("$.themes[?(@.systemId == 'minimal')].version", hasItems("0.3.0")))
            .andExpect(jsonPath("$.themes.length()").value(2))
            .andExpect(jsonPath("$.themes[?(@.systemId == 'homelab' && @.version == '0.2.0')]").isEmpty)
            .andExpect(jsonPath("$.themes[?(@.systemId == 'minimal' && @.version == '0.1.0')]").isEmpty)
            .andDo(
                documented(
                    "design-systems",
                    responseFields(
                        subsectionWithPath("default").description("앱 화면에서 쓰는 기본 디자인 시스템의 id와 version"),
                        subsectionWithPath("documentTheme").description("본문 없이 화면 흐름을 만들 때 적용하는 테마의 id와 version"),
                        subsectionWithPath("themes").description("문서 테마로 지정할 수 있는 systemId, version, 표시명(label)"),
                        subsectionWithPath("systems").description("이전 버전을 포함한 전체 설치 목록. id, version, label, name, 배포 명세 해시(sha256)"),
                    ),
                ),
            )
        mvc
            .perform(get("$path?systemId=minimal&version=0.1.0").principal(WebFixtures.agent))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.systemId").value("minimal"))
            .andExpect(jsonPath("$.version").value("0.1.0"))
            .andExpect(jsonPath("$.components").isNotEmpty)
            .andExpect(jsonPath("$.themeContract").doesNotExist())
            .andExpect(jsonPath("$.elements").doesNotExist())
    }

    @Test
    fun `both document themes expose the same components and elements`() {
        val json = JsonMapper.builder().build()

        fun catalog(url: String) =
            mvc
                .perform(get(url).principal(WebFixtures.agent))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.themeContract").value(1))
                .andExpect(jsonPath("$.components").isNotEmpty)
                .andExpect(jsonPath("$.elements").isNotEmpty)
                .andReturn()
                .response.contentAsByteArray
                .let(json::readTree)

        val first = catalog(homelab)
        val second = catalog(minimal)
        assertThat(first.path("primitives")).isEqualTo(second.path("primitives"))
        assertThat(first.path("primitives").size()).isEqualTo(10)
        assertThat(
            first
                .path("primitives")
                .path("shape")
                .path("shapes")
                .size(),
        ).isEqualTo(6)
        assertThat(first.path("sizing")).isEqualTo(second.path("sizing"))
        assertThat(first.path("sizing").toString()).isEqualTo("""["hug","fill","fixed","percent"]""")
        assertThat(first.path("components").size()).isEqualTo(11)
        assertThat(first.path("elements").size()).isEqualTo(16)
        assertThat(first.path("components")).isEqualTo(second.path("components"))
        assertThat(first.path("elements")).isEqualTo(second.path("elements"))
    }

    @Test
    fun `the selected component retains its Korean labels and machine values`() {
        mvc
            .perform(get("$homelab&component=wa-button").principal(WebFixtures.agent))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.systemId").value("homelab"))
            .andExpect(jsonPath("$.version").value("0.4.0"))
            .andExpect(jsonPath("$.themeContract").value(1))
            .andExpect(jsonPath("$.elements").doesNotExist())
            .andExpect(jsonPath("$.components.wa-input").doesNotExist())
            .andExpect(jsonPath("$.components.wa-button.label").value("버튼"))
            .andExpect(jsonPath("$.components.wa-button.content").value("text"))
            .andExpect(jsonPath("$.components.wa-button.props.variant.options[*].value", hasItems("brand")))
            .andExpect(jsonPath("$.components.wa-button.props.variant.options[*].label", hasItems("브랜드")))
            .andDo(
                documented(
                    "design-system-component",
                    queryParameters(
                        parameterWithName("systemId").optional().description("themes의 systemId 또는 systems의 id. version과 함께 지정한다"),
                        parameterWithName("version").optional().description("지정한 시스템에 설치된 정확한 버전"),
                        parameterWithName("component").optional().description("해당 버전의 부품 키. 생략하면 모든 부품을 돌려준다"),
                    ),
                    responseFields(
                        fieldWithPath("systemId").description("디자인 시스템 ID"),
                        fieldWithPath("version").description("선택한 버전"),
                        fieldWithPath("label").description("디자인 시스템 표시명"),
                        fieldWithPath("name").description("디자인 시스템 이름"),
                        fieldWithPath("themeContract").optional().description("문서 테마를 지원하는 버전에는 공통 명세 번호 1을 반환한다"),
                        subsectionWithPath("elements").type(JsonFieldType.OBJECT).optional().description("문서 테마 전체를 조회할 때 지원하는 화면 요소 명세"),
                        subsectionWithPath("primitives").type(JsonFieldType.OBJECT).optional().description("노드 종류별 이름과 shape의 허용 도형"),
                        subsectionWithPath("sizing").type(JsonFieldType.ARRAY).optional().description("축별 크기 모드"),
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

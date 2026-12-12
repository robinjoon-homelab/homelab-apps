package com.example.template.homelab.adapter.inbound.web

import ch.qos.logback.classic.Level
import com.example.template.homelab.adapterSettings
import com.example.template.homelab.application.model.AppOutputCatalog
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.AppColumnType
import com.example.template.homelab.domain.adapter.AppOutputColumn
import com.example.template.homelab.domain.adapter.AppOutputTable
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.PostgresCredentialRef
import com.example.template.homelab.domain.adapter.SettingsConflictException
import com.example.template.support.web.RestDocsWebTest
import com.example.template.support.web.documented
import com.example.template.support.web.problemFields
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.requestFields
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.restdocs.payload.PayloadDocumentation.subsectionWithPath
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.UUID

class HomelabAdapterApiDocumentationTest : RestDocsWebTest() {
    private val mapper = JsonMapper.builder().findAndAddModules().build()
    private val useCase = mockk<AdapterUseCase>()
    private val mvc = restDocsMockMvc(HomelabAdapterController(useCase, AdapterJson(mapper)), HomelabAdapterExceptionHandler())

    @Test
    fun `create returns the committed inactive version`() {
        val legacy = adapterSettings()
        val settings = legacy.copy(output = legacy.output.copy(connection = legacy.output.externalConnection().copy(passwordEnv = null)))
        val id = UUID.randomUUID()
        val persisted = settings.copy(output = settings.output.copy(credentialRef = PostgresCredentialRef(UUID.randomUUID(), id)))
        val password = "<new-password>"
        every { useCase.create(settings, password) } returns HomelabAdapter.create(id, persisted, Instant.EPOCH)
        mvc
            .perform(
                post(
                    "/admin/adapters/data",
                ).contentType(APPLICATION_JSON).content(mapper.writeValueAsString(SettingsSubmission(settings, password))),
            ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.active").value(false))
            .andExpect(jsonPath("$.current.number").value(1))
            .andExpect(jsonPath("$.current.settings.output.credentialRef.id").isString)
            .andExpect(jsonPath("$.password").doesNotExist())
            .andExpect(jsonPath("$.current.settings.output.connection.password").doesNotExist())
            .andDo(
                documented(
                    "homelab-create",
                    requestFields(
                        fieldWithPath("settings.name").description("어댑터 이름"),
                        fieldWithPath("settings.slug").description("/ingest/ 아래의 고유 수신 경로"),
                        subsectionWithPath("settings.input").description("필드 경로, 자료형, 필수 여부"),
                        subsectionWithPath("settings.sequences").description("처리기 1~3개를 포함하는 독립 시퀀스 배열"),
                        subsectionWithPath("settings.output").description("PostgreSQL 연결 정보, 대상 스키마·테이블과 매핑"),
                        fieldWithPath("password").optional().description("외부 연결의 최초 등록 DB 비밀번호. 예시는 자리 표시자입니다."),
                        subsectionWithPath("newTable").type(JsonFieldType.OBJECT).optional().description("앱 DB의 생성 예정 테이블 정의"),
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
    fun `app catalog reports availability and registered output table definitions`() {
        val table = AppOutputTable("probe", listOf(AppOutputColumn("id", AppColumnType.BIGSERIAL)))
        every { useCase.appTables() } returns AppOutputCatalog(true, listOf(table), "app_fixture")
        mvc
            .perform(get("/admin/adapters/data/app-tables"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.available").value(true))
            .andExpect(jsonPath("$.schema").value("adapter_output"))
            .andExpect(jsonPath("$.tables[0].columns[0].type").value("BIGSERIAL"))
            .andDo(
                documented(
                    "homelab-app-output-catalog",
                    responseFields(
                        fieldWithPath("available").description("업무 DB가 PostgreSQL이고 앱 DB 출력을 사용할 수 있는지 여부"),
                        fieldWithPath("schema").description("앱 출력용 고정 스키마"),
                        fieldWithPath("database").optional().description("업무 데이터베이스 이름"),
                        subsectionWithPath("tables").description("등록된 테이블과 컬럼 정의"),
                        subsectionWithPath("types").description("지원 PostgreSQL 타입, 구조화 매개값과 배열 허용 여부"),
                    ),
                ),
            )
    }

    @Test
    fun `new table preflight responds with no content`() {
        val table = AppOutputTable("probe", listOf(AppOutputColumn("id", AppColumnType.BIGSERIAL)))
        justRun { useCase.validateNewTable(table) }
        mvc
            .perform(
                post("/admin/adapters/data/app-tables/validate").contentType(APPLICATION_JSON).content(mapper.writeValueAsString(table)),
            ).andExpect(status().isNoContent)
            .andDo(
                documented(
                    "homelab-app-output-preflight",
                    requestFields(
                        fieldWithPath("name").description("출력 테이블 이름"),
                        subsectionWithPath("columns").description("컬럼 이름, 타입과 허용하는 타입 매개값"),
                    ),
                ),
            )
    }

    @Test
    fun `new connections cannot select a server environment password at creation`() {
        val settings = adapterSettings()
        mvc
            .perform(post("/admin/adapters/data").contentType(APPLICATION_JSON).content(mapper.writeValueAsString(settings)))
            .andExpect(status().isUnprocessableContent)
            .andExpect(jsonPath("$.field").value("output.connection.password"))
    }

    @Test
    fun `explicit JSON null is rejected as an unwrapped submission`() {
        mvc
            .perform(post("/admin/adapters/data").contentType(APPLICATION_JSON).content("null"))
            .andExpect(status().isUnprocessableContent)
            .andExpect(jsonPath("$.field").value("output.connection.password"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["DEBUG", "TRACE"])
    @ResourceLock(Resources.GLOBAL)
    fun `MVC logs mask the submitted connection password`(logLevel: String) {
        val password = "fixture-${UUID.randomUUID()}"
        val sample = adapterSettings()
        val connection = sample.output.externalConnection().copy(passwordEnv = null)
        val settings = sample.copy(output = sample.output.copy(connection = connection))
        val id = UUID.randomUUID()
        val registered = settings.copy(output = settings.output.copy(credentialRef = PostgresCredentialRef(UUID.randomUUID(), id)))
        val adapter = HomelabAdapter.create(id, registered, Instant.EPOCH)
        val body = """{"password":"$password","settings":${mapper.writeValueAsString(settings)}}"""
        every { useCase.create(settings, password) } returns adapter
        every { useCase.save(id, 1, any()) } returns adapter
        justRun { useCase.checkConnection(null, connection, password) }
        val level = Level.toLevel(logLevel)
        val base = "/admin/adapters/data"
        val edit = mapper.writeValueAsString(SettingsEdit(1, settings, password))
        val check = mapper.writeValueAsString(ConnectionCheck(null, connection, password))
        assertPasswordHidden(post(base).content(body), 201, level, password)
        assertPasswordHidden(post("$base/{id}/settings", id).content(edit), 200, level, password)
        assertPasswordHidden(post("$base/connection-check").content(check), 204, level, password)

        val invalid = AdapterRuleViolation("output.connection.password", "DB 비밀번호를 확인하세요.", IllegalArgumentException(password))
        every { useCase.create(settings, password) } throws invalid
        every { useCase.save(id, 1, any()) } throws invalid
        every { useCase.checkConnection(null, connection, password) } throws invalid
        assertPasswordHidden(post(base).content(body), 422, level, password)
        assertPasswordHidden(post("$base/{id}/settings", id).content(edit), 422, level, password)
        assertPasswordHidden(post("$base/connection-check").content(check), 422, level, password)
    }

    private fun assertPasswordHidden(
        request: MockHttpServletRequestBuilder,
        expectedStatus: Int,
        level: Level,
        password: String,
    ) {
        val source = RequestResponseBodyMethodProcessor::class.java
        val (response, events) =
            captureRequest(source, level) {
                mvc.perform(request.contentType(APPLICATION_JSON)).andReturn().response
            }
        assertThat(response.status).isEqualTo(expectedStatus)
        when (expectedStatus) {
            204 -> assertThat(response.contentAsString).isEmpty()
            422 -> assertThat(response.contentAsString).contains("output.connection.password", "DB 비밀번호를 확인하세요.")
            else -> assertThat(response.contentAsString).contains("credentialRef", "versions", "current")
        }
        assertThat(events.any { it.loggerName == source.name && it.level == level && "application/json" in it.formattedMessage })
            .describedAs("MVC logged this JSON submission at %s", level)
            .isTrue()
        assertPrivate(response, events, password)
    }

    @Test
    fun `legacy version conflict explains why restore is unavailable`() {
        val id = UUID.randomUUID()
        val reason = "기존 설정 이력이 5개를 초과해 새 버전을 만들 수 없습니다."
        every { useCase.restore(id, 6, 1) } throws SettingsConflictException(reason)
        mvc
            .perform(post("/admin/adapters/data/{id}/restore", id).contentType(APPLICATION_JSON).content("""{"version":6,"source":1}"""))
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.detail").value(reason))
            .andExpect(jsonPath("$.versions").doesNotExist())
    }

    @Test
    fun `connection check returns no persisted settings or submitted password`() {
        val connection = adapterSettings().output.externalConnection().copy(passwordEnv = null, tls = null)
        val request =
            """
            {"connection":{"host":"127.0.0.1","port":5432,"database":"lab","user":"sample"},"password":"<new-password>"}
            """.trimIndent()
        justRun { useCase.checkConnection(null, connection, "<new-password>") }
        mvc
            .perform(
                post("/admin/adapters/data/connection-check")
                    .contentType(APPLICATION_JSON)
                    .content(request),
            ).andExpect(status().isNoContent)
            .andDo(
                documented(
                    "homelab-connection-check",
                    requestFields(
                        fieldWithPath("id").type(JsonFieldType.STRING).optional().description("기존 등록 자격을 확인할 어댑터 UUID"),
                        subsectionWithPath("connection").description("호스트, 포트, DB, 사용자 및 선택 TLS 설정. 생략하면 TLS 우선 모드입니다."),
                        fieldWithPath("password").optional().description("입력한 새 DB 비밀번호. 예시는 자리 표시자입니다."),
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
                        subsectionWithPath("newTable").type(JsonFieldType.OBJECT).optional().description("앱 DB의 생성 예정 테이블 정의"),
                        fieldWithPath("sample").description("원본 JSON 텍스트"),
                        fieldWithPath("includeOutput").description("true이면 병합 결과로 컬럼 매핑도 계산"),
                    ),
                    responseFields(*problemFields(), fieldWithPath("field").description("수정할 필드 경로")),
                ),
            )
    }
}

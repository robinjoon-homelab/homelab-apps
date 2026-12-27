package xyz.robinjoon.flowbook.access.adapter.inbound.web

import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInfo
import org.springframework.http.MediaType
import org.springframework.restdocs.ManualRestDocumentation
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.delete
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.mockmvc.RestDocumentationResultHandler
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse
import org.springframework.restdocs.operation.preprocess.Preprocessors.prettyPrint
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.requestFields
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.restdocs.request.RequestDocumentation.formParameters
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.restdocs.request.RequestDocumentation.queryParameters
import org.springframework.restdocs.snippet.Snippet
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.security.web.csrf.DefaultCsrfToken
import org.springframework.security.web.method.annotation.CsrfTokenArgumentResolver
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder
import xyz.robinjoon.flowbook.access.AccessFixtures
import xyz.robinjoon.flowbook.access.application.model.AuthorizationStart
import xyz.robinjoon.flowbook.access.application.model.OAuthException
import xyz.robinjoon.flowbook.access.application.model.TokenSet
import xyz.robinjoon.flowbook.access.application.port.input.AuthorizationUseCase
import xyz.robinjoon.flowbook.access.application.port.input.ClientRegistrationUseCase
import xyz.robinjoon.flowbook.access.application.port.input.ConnectionUseCase
import xyz.robinjoon.flowbook.access.application.port.input.TokenUseCase
import xyz.robinjoon.flowbook.access.domain.client.OAuthClient
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerKind
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.application.model.CallerPrincipal

class AccessApiDocumentationTest {
    // 확장 대신 직접 열고 닫아야 MockMvc를 val로 만들 수 있다.
    private val documentation = ManualRestDocumentation()
    private val authorization = mockk<AuthorizationUseCase>()
    private val registrations = mockk<ClientRegistrationUseCase>()
    private val tokens = mockk<TokenUseCase>()
    private val connections = mockk<ConnectionUseCase>()
    private val mvc: MockMvc =
        MockMvcBuilders
            .standaloneSetup(
                MeController(),
                ConnectionController(connections),
                OAuthMetadataController(AccessFixtures.settings),
                AuthorizationController(authorization),
                RegistrationController(registrations),
                TokenController(tokens),
            ).setControllerAdvice(AccessExceptionHandler())
            .setCustomArgumentResolvers(CsrfTokenArgumentResolver())
            .apply<StandaloneMockMvcBuilder>(
                documentationConfiguration(documentation)
                    .uris()
                    .withScheme("https")
                    .withHost("flow.example.com")
                    .withPort(443),
            ).build()

    @BeforeEach
    fun startDocumentation(test: TestInfo) {
        documentation.beforeTest(javaClass, test.testMethod.orElseThrow().name)
        every { connections.list() } returns listOf(AccessFixtures.connection())
        justRun { connections.revoke(AccessFixtures.connection().id) }
    }

    @AfterEach
    fun finishDocumentation() = documentation.afterTest()

    @Test
    fun `로그인한 사람을 알려 준다`() {
        mvc
            .perform(
                get("/api/me")
                    .principal(CallerPrincipal(Caller(CallerKind.HUMAN, "robinjoon", CallerPermission.EDIT)))
                    .requestAttr(CsrfToken::class.java.name, DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "csrf-example")),
            ).andExpect(status().isOk)
            .andDo(
                documented(
                    "me",
                    responseFields(
                        fieldWithPath("login").description("GitHub 로그인 이름"),
                        fieldWithPath("csrfToken").description("상태를 바꾸는 요청의 `X-CSRF-TOKEN` 헤더에 넣을 값. 로그아웃할 때까지 쓸 수 있다"),
                    ),
                ),
            )
    }

    @Test
    fun `연결 목록에는 토큰 정보가 없다`() {
        mvc
            .perform(get("/api/connections"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$[0].permission").value("comment"))
            .andDo(
                documented(
                    "connections-list",
                    responseFields(
                        fieldWithPath("[].id").description("연결 ID"),
                        fieldWithPath("[].clientName").description("클라이언트가 스스로 적은 이름"),
                        fieldWithPath("[].clientHost").type(JsonFieldType.STRING).optional().description("서버가 확인한 출처. 확인하지 못했으면 null"),
                        fieldWithPath("[].permission").description("`read`, `comment`, `edit` 중 하나"),
                        fieldWithPath("[].spaces").type(JsonFieldType.ARRAY).optional().description("다룰 수 있는 스페이스 ID. 전체면 null"),
                        fieldWithPath("[].createdAt").description("연결한 시각"),
                        fieldWithPath("[].lastUsedAt").type(JsonFieldType.STRING).optional().description("마지막으로 쓴 시각. 1분 단위로 남긴다"),
                        fieldWithPath("[].expiresAt").description("연결이 끝나는 시각"),
                        fieldWithPath("[].revokedAt").type(JsonFieldType.STRING).optional().description("회수한 시각. 회수하지 않았으면 null"),
                    ),
                ),
            )
    }

    @Test
    fun `연결을 회수한다`() {
        mvc
            .perform(delete("/api/connections/{id}", AccessFixtures.connection().id.value))
            .andExpect(status().isNoContent)
            .andDo(documented("connections-revoke"))
    }

    @Test
    fun `보호 리소스 메타데이터가 인가 서버를 알려 준다`() {
        for (path in listOf("/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp")) {
            mvc
                .perform(get(path))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.resource").value("https://flow.example.com/mcp"))
                .andExpect(jsonPath("$.authorization_servers[0]").value("https://flow.example.com"))
                .andDo(documented("oauth-protected-resource"))
        }
    }

    @Test
    fun `인가 서버 메타데이터가 받는 방식을 알려 준다`() {
        mvc
            .perform(get("/.well-known/oauth-authorization-server"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.issuer").value("https://flow.example.com"))
            .andExpect(jsonPath("$.code_challenge_methods_supported").value("S256"))
            .andExpect(jsonPath("$.token_endpoint_auth_methods_supported").value("none"))
            .andExpect(jsonPath("$.client_id_metadata_document_supported").value(true))
            .andExpect(jsonPath("$.authorization_response_iss_parameter_supported").value(true))
            .andDo(documented("oauth-authorization-server"))
    }

    @Test
    fun `인가 요청이 맞으면 승인 화면으로 보낸다`() {
        every { authorization.begin(any()) } returns AuthorizationStart.Started(AccessFixtures.request().id)

        mvc
            .perform(
                get("/oauth/authorize")
                    .queryParam("response_type", "code")
                    .queryParam("client_id", AccessFixtures.CLAUDE_CODE)
                    .queryParam("redirect_uri", AccessFixtures.CALLBACK)
                    .queryParam("state", "state")
                    .queryParam("code_challenge", AccessFixtures.CHALLENGE)
                    .queryParam("code_challenge_method", "S256")
                    .queryParam("scope", "edit")
                    .queryParam("resource", "https://flow.example.com/mcp"),
            ).andExpect(status().isFound)
            .andExpect(header().string("Location", "/oauth/authorize?request=${AccessFixtures.request().id}"))
            .andDo(
                documented(
                    "oauth-authorize",
                    queryParameters(
                        parameterWithName("response_type").description("`code`만 받는다"),
                        parameterWithName("client_id").description("메타데이터 문서의 https 주소 또는 등록해서 받은 ID"),
                        parameterWithName("redirect_uri").description("등록한 주소. loopback http는 포트가 달라도 된다"),
                        parameterWithName("state").optional().description("돌아갈 때 그대로 붙인다"),
                        parameterWithName("code_challenge").description("PKCE challenge"),
                        parameterWithName("code_challenge_method").description("`S256`만 받는다"),
                        parameterWithName("scope").optional().description("승인 화면에서 미리 고를 권한. 실제 권한은 소유자가 정한다"),
                        parameterWithName("resource").optional().description("이 서버의 MCP 주소"),
                    ),
                ),
            )
    }

    @Test
    fun `동적으로 등록한 클라이언트에 ID를 준다`() {
        every { registrations.register(any()) } returns
            OAuthClient.register("client_example", AccessFixtures.client.metadata, AccessFixtures.now)

        mvc
            .perform(
                post("/oauth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"client_name":"Claude Code","redirect_uris":["http://localhost/callback"]}"""),
            ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.client_id").value("client_example"))
            .andExpect(jsonPath("$.token_endpoint_auth_method").value("none"))
            .andDo(
                documented(
                    "oauth-register",
                    requestFields(
                        fieldWithPath("client_name").optional().description("승인 화면에 보일 이름"),
                        fieldWithPath("redirect_uris").description("https 또는 loopback http 주소. 1~10개이고 하나에 2,000자까지다"),
                    ),
                ),
            )
    }

    @Test
    fun `코드를 토큰으로 바꾼다`() {
        every { tokens.exchange(any()) } returns TokenSet("access_example", "refresh_example", 3600, "comment")

        mvc
            .perform(
                post("/oauth/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .param("grant_type", "authorization_code")
                    .param("client_id", AccessFixtures.CLAUDE_CODE)
                    .param("code", "code_example")
                    .param("code_verifier", AccessFixtures.VERIFIER)
                    .param("redirect_uri", AccessFixtures.CALLBACK),
            ).andExpect(status().isOk)
            .andExpect(header().string("Cache-Control", "no-store"))
            .andDo(
                documented(
                    "oauth-token",
                    formParameters(
                        parameterWithName("grant_type").description("`authorization_code` 또는 `refresh_token`"),
                        parameterWithName("client_id").description("인가 요청에 쓴 ID"),
                        parameterWithName("code").description("승인하고 받은 코드. 10분 안에 한 번만 쓸 수 있다"),
                        parameterWithName("code_verifier").description("PKCE verifier"),
                        parameterWithName("redirect_uri").description("인가 요청에 쓴 주소"),
                    ),
                    responseFields(
                        fieldWithPath("access_token").description("`/mcp`에 쓰는 토큰"),
                        fieldWithPath("token_type").description("`Bearer`"),
                        fieldWithPath("expires_in").description("접근 토큰이 끝날 때까지 남은 초"),
                        fieldWithPath("refresh_token").description("다음 토큰을 받을 때 한 번만 쓸 수 있다"),
                        fieldWithPath("scope").description("소유자가 준 권한"),
                    ),
                ),
            )
    }

    @Test
    fun `이미 쓴 갱신 토큰은 OAuth 오류로 답한다`() {
        every { tokens.refresh(any()) } throws OAuthException("invalid_grant", "the refresh token is unknown")

        mvc
            .perform(
                post("/oauth/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .param("grant_type", "refresh_token")
                    .param("refresh_token", "refresh_example"),
            ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.error").value("invalid_grant"))
            .andDo(documented("oauth-token-error"))
        mvc
            .perform(post("/oauth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED).param("grant_type", "password"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.error").value("unsupported_grant_type"))
    }

    @Test
    fun `클라이언트가 토큰을 돌려준다`() {
        justRun { tokens.revoke("refresh_example") }

        mvc
            .perform(post("/oauth/revoke").contentType(MediaType.APPLICATION_FORM_URLENCODED).param("token", "refresh_example"))
            .andExpect(status().isOk)
            .andDo(documented("oauth-revoke", formParameters(parameterWithName("token").description("접근 토큰 또는 갱신 토큰"))))
    }

    private fun documented(
        identifier: String,
        vararg snippets: Snippet,
    ): RestDocumentationResultHandler = document(identifier, preprocessResponse(prettyPrint()), *snippets)
}

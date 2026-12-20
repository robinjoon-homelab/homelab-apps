package xyz.robinjoon.agentdocs.access.adapter.inbound.web

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.requestFields
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import xyz.robinjoon.agentdocs.access.application.AccessFixtures
import xyz.robinjoon.agentdocs.access.application.model.AppLoginTicket
import xyz.robinjoon.agentdocs.access.application.port.input.AppLoginUseCase
import xyz.robinjoon.agentdocs.access.application.port.input.WebSessionUseCase
import xyz.robinjoon.agentdocs.access.domain.InvalidAccessException
import xyz.robinjoon.agentdocs.support.web.RestDocsWebTest
import xyz.robinjoon.agentdocs.support.web.documented

class AppLoginApiDocumentationTest : RestDocsWebTest() {
    private val apps = mockk<AppLoginUseCase>()
    private val sessions = mockk<WebSessionUseCase>()
    private val mvc = restDocsMockMvc(AppLoginController(apps, sessions, AccessFixtures.settings), AccessExceptionHandler())
    private val common = """"issuer":"https://docs.example.com","redirectUri":"http://127.0.0.1:53001/oauth/callback","state":"${"s".repeat(
        43,
    )}""""

    @Test
    fun `앱 요청을 등록하고 공개 서버 주소와 요청 ID를 돌려준다`() {
        every { apps.start(any()) } returns AppLoginTicket(AccessFixtures.settings.issuer, "i".repeat(43))
        mvc.perform(get("/api/app-login/csrf")).andExpect(status().isNoContent)

        fun start() =
            post("/api/app-login/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{$common,"challenge":"E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM","method":"S256"}""")
        mvc.perform(start().header("Authorization", "Bearer example")).andExpect(status().isForbidden)
        mvc.perform(start()).andExpect(status().isOk).andDo(
            documented(
                "app-login-start",
                requestFields(
                    fieldWithPath("issuer").description("이 서버의 공개 주소"),
                    fieldWithPath("redirectUri").description("앱이 준비한 복귀 주소"),
                    fieldWithPath("state").description("앱에서 새로 만든 난수"),
                    fieldWithPath("challenge").description("PKCE 검증자의 SHA-256을 패딩 없는 Base64url로 인코딩한 값"),
                    fieldWithPath("method").description("S256"),
                ),
                responseFields(
                    fieldWithPath("issuer").description("이 서버의 공개 주소"),
                    fieldWithPath("requestId").description("GitHub 인증을 시작할 때 한 번만 쓰는 요청 ID"),
                ),
            ),
        )
        every { apps.start(any()) } throws InvalidAccessException("invalid app login")
        mvc.perform(start()).andExpect(status().isBadRequest)
    }

    @Test
    fun `교환에 성공할 때만 사람 세션 쿠키를 발급한다`() {
        every { apps.exchange(any()) } returnsMany listOf(AccessFixtures.ownerId, null)
        every { sessions.start(AccessFixtures.ownerId) } returns "adt_w_example"

        fun exchange() =
            post("/api/app-login/exchange")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{$common,"code":"${"c".repeat(43)}","verifier":"dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"}""")
        mvc
            .perform(exchange())
            .andExpect(status().isNoContent)
            .andExpect(cookie().secure("agent_docs_session", true))
            .andExpect(cookie().httpOnly("agent_docs_session", true))
            .andDo(
                documented(
                    "app-login-exchange",
                    requestFields(
                        fieldWithPath("issuer").description("시작과 같은 서버 주소"),
                        fieldWithPath("redirectUri").description("시작과 같은 복귀 주소"),
                        fieldWithPath("state").description("앱에서 만든 원래 state"),
                        fieldWithPath("code").description("앱 복귀 주소로 받은 일회용 인가 코드"),
                        fieldWithPath("verifier").description("앱 메모리에 보관한 PKCE 검증자"),
                    ),
                ),
            )
        mvc.perform(exchange()).andExpect(status().isBadRequest).andExpect(cookie().doesNotExist("agent_docs_session"))
    }
}

package xyz.robinjoon.tosstrading.trading.adapter.inbound.web

import homelab.thymeleaf.saveRenderedPage
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import org.assertj.core.api.Assertions.assertThat
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.restdocs.test.autoconfigure.AutoConfigureRestDocs
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import xyz.robinjoon.tosstrading.config.AdminSecurityConfig
import xyz.robinjoon.tosstrading.trading.application.model.BalanceView
import xyz.robinjoon.tosstrading.trading.application.model.BookView
import xyz.robinjoon.tosstrading.trading.application.model.Dashboard
import xyz.robinjoon.tosstrading.trading.application.model.FillView
import xyz.robinjoon.tosstrading.trading.application.model.HoldingView
import xyz.robinjoon.tosstrading.trading.application.model.OperationView
import xyz.robinjoon.tosstrading.trading.application.model.QuoteLevel
import xyz.robinjoon.tosstrading.trading.application.model.SignalView
import xyz.robinjoon.tosstrading.trading.application.model.TradingEvent
import xyz.robinjoon.tosstrading.trading.application.port.input.Rejection
import xyz.robinjoon.tosstrading.trading.application.port.input.TradingRejected
import xyz.robinjoon.tosstrading.trading.application.port.input.TradingUseCase
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@WebMvcTest(
    controllers = [DashboardController::class],
    properties = ["app.admin.username=operator", "app.admin.password=fixture"],
)
@AutoConfigureRestDocs
@Import(AdminSecurityConfig::class)
@ExtendWith(OutputCaptureExtension::class)
class DashboardControllerTest
    @Autowired
    constructor(
        private val mvc: MockMvc,
        private val trading: TradingUseCase,
    ) {
        private val admin = user("operator").roles("ADMIN")

        @Test
        fun `처음에는 키 등록과 가상 원금을 표시하고 모든 변경 폼에 토큰을 넣는다`() {
            every { trading.dashboard() } returns initialDashboard()
            val page = page("initial")
            assertThat(page.select("main").text()).contains("$1,000.00", "아직 기록이 없습니다", "키 등록")
            assertThat(page.select("form").eachAttr("action")).containsExactlyInAnyOrder("/logout", "/settings", "/connection")
            assertThat(page.select("form[method=post] input[name=_csrf][type=hidden]").eachAttr("value")).hasSize(3)
            assertThat(page.select("input[type=password][required]").eachAttr("name")).containsExactly("clientId", "clientSecret")
            assertThat(page.select("input[type=password][value]")).isEmpty()
            assertThat(page.select("input[name=limit][min=0.01][max=300][step=0.01]")).hasSize(1)
        }

        @Test
        fun `운용 중에는 변경을 막고 최근 판단과 체결 시세를 미국 동부 시각으로 표시한다`() {
            every { trading.dashboard() } returns activeDashboard(running = true)
            val page = page("running")
            assertThat(page.select("form[action=/stop] input[name=_csrf]")).hasSize(1)
            assertThat(page.select("form[action=/start], form[action=/connection]")).isEmpty()
            assertThat(page.select("form[action=/settings], input[name=limit]")).isEmpty()
            assertThat(page.select("#settings").text()).contains("수수료를 포함한 1회 매수 한도 $300.00")
            assertThat(page.select("main").text()).contains("운용 중", "매도 미체결", "2026.07.01 09:45:00", "$9.6096", "-$1.25")
            assertThat(page.select("#history").text()).contains("매수 체결", "미체결", "조회 실패", "$10.01 × 2주", "$10.01 · 20주", "$210.00")
            assertThat(page.select("main").text()).contains("다음 정규장", "수수료를 포함", "하루 한 번만", "미국 일부 거래소")
            assertThat(page.select("#history script")).isEmpty()
        }

        @Test
        fun `정지하면 키 교체와 재시작을 허용하고 보유 중인 수량과 손절 중단을 알린다`() {
            every { trading.dashboard() } returns activeDashboard(running = false)
            val page = page("stopped")
            assertThat(page.select("form[action=/start] input[name=_csrf]")).hasSize(1)
            assertThat(page.select("form[action=/stop], input[type=password][value]")).isEmpty()
            assertThat(page.select("main").text()).contains("키 교체", "2주", "손절과 폐장 전 매도도 멈춥니다")
        }

        @ParameterizedTest
        @ValueSource(strings = ["/connection", "/settings", "/start", "/stop"])
        fun `관리자 권한과 유효한 CSRF 토큰이 모두 필요하다`(path: String) {
            mvc.perform(post(path).with(admin)).andExpect(status().isForbidden)
            mvc.perform(post(path).with(user("guest")).with(csrf())).andExpect(status().isForbidden)
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `키 등록 성공과 실패 모두 입력값을 응답과 로그에 남기지 않는다`(
            rejected: Boolean,
            output: CapturedOutput,
        ) {
            val clientId = UUID.randomUUID().toString()
            val secret = UUID.randomUUID().toString()
            every { trading.dashboard() } returns initialDashboard()
            if (rejected) {
                every { trading.connect(any()) } throws TradingRejected(Rejection.INVALID_KEYS)
            } else {
                every { trading.connect(any()) } just runs
            }
            val result =
                mvc
                    .perform(form("/connection").param("clientId", clientId).param("clientSecret", secret))
                    .andExpect(status().isFound)
                    .andExpect(redirectedUrl("/"))
                    .andReturn()
            val home = mvc.perform(get("/").with(admin).flashAttrs(result.flashMap)).andExpect(status().isOk).andReturn()
            val message = Jsoup.parse(home.response.contentAsString).select("main [role=status]").text()
            assertThat(message).contains(if (rejected) "다시 입력" else "저장했습니다")
            assertThat(responseText(result) + responseText(home) + output.all).doesNotContain(clientId, secret)
        }

        @Test
        fun `키를 쿼리로 보내거나 필드가 중복되면 등록을 거부한다`() {
            every { trading.connect(any()) } just runs
            mvc
                .perform(form("/connection").queryParam("clientId", "query").param("clientSecret", "fixture"))
                .andExpect(flash().attribute("noticeError", true))
            mvc
                .perform(form("/connection").param("clientId", "one", "two").param("clientSecret", "fixture"))
                .andExpect(flash().attribute("noticeError", true))
        }

        @Test
        fun `한도와 운용 상태 변경 후 홈으로 돌아간다`() {
            every { trading.changeLimit("0.01".toBigDecimal()) } just runs
            every { trading.start() } just runs
            every { trading.stop() } just runs
            mvc.perform(form("/settings").formField("limit", "0.01")).andExpect(redirectedUrl("/")).andDo(document("update-limit"))
            mvc.perform(form("/start")).andExpect(redirectedUrl("/"))
            mvc.perform(form("/stop")).andExpect(redirectedUrl("/"))
        }

        @ParameterizedTest
        @ValueSource(strings = ["", "0.001", "1e99", "bad", "300.01"])
        fun `한도 형식과 업무 오류는 안전한 안내를 남긴다`(value: String) {
            every { trading.changeLimit("300.01".toBigDecimal()) } throws TradingRejected(Rejection.INVALID_LIMIT)
            mvc
                .perform(form("/settings").param("limit", value))
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attribute("noticeError", true))
        }

        private fun form(path: String) = post(path).with(admin).with(csrf()).contentType(MediaType.APPLICATION_FORM_URLENCODED)

        private fun responseText(result: MvcResult): String {
            val response = result.response
            return response.contentAsString + response.headerNames.associateWith(response::getHeaders) + result.flashMap
        }

        private fun page(name: String): Document {
            val html =
                mvc
                    .perform(get("/").with(admin))
                    .andExpect(status().isOk)
                    .andReturn()
                    .response.contentAsString
            saveRenderedPage(name, html)
            return Jsoup.parse(html)
        }

        @TestConfiguration(proxyBeanMethods = false)
        class Ports {
            @Bean
            fun clock(): Clock = Clock.systemUTC()

            @Bean
            fun trading(): TradingUseCase = mockk()
        }
    }

private fun initialDashboard() =
    Dashboard(
        OperationView(null, false, "300".toBigDecimal(), null, null, "키 미등록"),
        BalanceView("1000".toBigDecimal(), "0".toBigDecimal(), null, null),
        null,
        null,
        emptyList(),
    )

private fun activeDashboard(running: Boolean): Dashboard {
    val at = Instant.parse("2026-07-01T13:45:00Z")
    val date = LocalDate.parse("2026-07-01")
    val price = "10.01".toBigDecimal()
    val holding = HoldingView(2, price, "20.03".toBigDecimal(), at, "9.6096".toBigDecimal(), true)
    val book = BookView(at, QuoteLevel(price, "20".toBigDecimal()), null)
    val signal = SignalView(date, "200".toBigDecimal(), "208".toBigDecimal(), "210".toBigDecimal())
    val fill = FillView(2, price, "0.01".toBigDecimal(), null)
    return Dashboard(
        OperationView(at, running, "300".toBigDecimal(), at, at.plusSeconds(60), "호가 확인 대기"),
        BalanceView("978.72".toBigDecimal(), "-1.25".toBigDecimal(), date, holding),
        signal,
        book,
        listOf(
            TradingEvent(at, "조회 실패", "<script>test</script>", null, null, null),
            TradingEvent(at, "미체결", "매수 호가 없음", null, book, null),
            TradingEvent(at, "매수 체결", "진입 조건 충족", fill, book, signal),
        ),
    )
}

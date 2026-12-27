package xyz.robinjoon.tosstrading.trading.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import xyz.robinjoon.tosstrading.trading.application.port.input.Rejection
import xyz.robinjoon.tosstrading.trading.application.port.input.TradingRejected
import xyz.robinjoon.tosstrading.trading.application.port.input.TradingUseCase

@Controller
class DashboardController(
    private val trading: TradingUseCase,
) {
    @GetMapping("/")
    fun dashboard(model: Model): String {
        model.addAttribute("view", DashboardView(trading.dashboard()))
        return "dashboard"
    }

    @PostMapping("/connection", consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE])
    fun connect(
        request: HttpServletRequest,
        redirect: RedirectAttributes,
    ): String {
        val clientId = request.formValue("clientId")
        val clientSecret = request.formValue("clientSecret")
        if (clientId.isNullOrBlank() || clientSecret.isNullOrBlank()) throw TradingRejected(Rejection.INVALID_KEYS)
        trading.connect(TossKeys(clientId, clientSecret))
        return redirect.home("토스증권 API 키를 저장했습니다. 모의매매를 시작할 수 있습니다.")
    }

    @PostMapping("/settings", consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE])
    fun settings(
        request: HttpServletRequest,
        redirect: RedirectAttributes,
    ): String {
        val limit = request.formValue("limit")?.takeIf { it.matches(dollarAmount) } ?: throw TradingRejected(Rejection.INVALID_LIMIT)
        trading.changeLimit(limit.toBigDecimal())
        return redirect.home("매수 한도를 저장했습니다.")
    }

    @PostMapping("/start")
    fun start(redirect: RedirectAttributes): String {
        trading.start()
        return redirect.home("모의매매를 시작했습니다.")
    }

    @PostMapping("/stop")
    fun stop(redirect: RedirectAttributes): String {
        trading.stop()
        return redirect.home("매수와 매도를 정지했습니다. 보유 수량은 그대로 유지합니다.")
    }

    @ExceptionHandler(TradingRejected::class)
    fun rejected(
        failure: TradingRejected,
        redirect: RedirectAttributes,
    ): String {
        redirect.addFlashAttribute("noticeError", true)
        return redirect.home(failure.reason.message())
    }

    // 서블릿은 쿼리와 본문을 합치므로 쿼리나 중복 값이 있는 입력은 사용하지 않는다.
    private fun HttpServletRequest.formValue(name: String): String? =
        if (queryString == null) getParameterValues(name)?.singleOrNull() else null

    private fun RedirectAttributes.home(message: String): String {
        addFlashAttribute("notice", message)
        return "redirect:/"
    }
}

private val dollarAmount = Regex("""(?:[0-9]{1,3}(\.[0-9]{1,2})?|\.[0-9]{1,2})""")

private fun Rejection.message(): String =
    when (this) {
        Rejection.INVALID_KEYS -> "인증 정보를 확인할 수 없습니다. API 키와 시크릿을 다시 입력하세요."
        Rejection.FORBIDDEN -> "시세 조회 권한이 없습니다. 토스증권에서 API 권한을 확인하세요."
        Rejection.RATE_LIMITED -> "시세 조회 요청이 너무 많습니다. 잠시 후 다시 시도하세요."
        Rejection.UNAVAILABLE -> "토스증권에 연결할 수 없습니다. 잠시 후 다시 시도하세요."
        Rejection.INVALID_LIMIT -> "매수 한도는 0.01~300달러 범위에서 소수점 둘째 자리까지 입력하세요."
        Rejection.STOP_FIRST -> "모의매매를 정지한 뒤 설정을 변경하세요."
        Rejection.CONNECT_FIRST -> "토스증권 API 키와 시크릿을 먼저 등록하세요."
        Rejection.KEY_UNREADABLE -> "저장된 키를 읽을 수 없습니다. API 키와 시크릿을 다시 등록하세요."
        Rejection.STALE_CHANGE -> "설정이 변경되었습니다. 최신 상태를 확인하고 다시 시도하세요."
    }

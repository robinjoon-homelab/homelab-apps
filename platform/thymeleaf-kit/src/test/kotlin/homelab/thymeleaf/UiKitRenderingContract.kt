package homelab.thymeleaf

import org.assertj.core.api.Assertions.assertThat
import org.jsoup.Jsoup
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable

private const val FAILED_NOTICE = "아이디 또는 비밀번호가 올바르지 않습니다."
private const val LOCKED_NOTICE = "로그인 시도가 너무 많습니다. 잠시 후 다시 시도하세요."
private const val LOGGED_OUT_NOTICE = "로그아웃했습니다."
private const val INTERNAL_DETAIL = "internal-failure-detail"

abstract class UiKitRenderingContract(
    private val loginAction: String,
    private val logoutAction: String,
) {
    private val mockMvc = pageMockMvc(UiKitPreviewController())

    @Test
    fun `login page shows the form without a notice`() {
        val html = mockMvc.renderedPage("/preview/login", "login")

        val page = Jsoup.parse(html)
        val form = page.expectFirst("main form[method=post]")
        assertThat(form.attr("action")).isEqualTo(loginAction)
        assertThat(form.select("button[type=submit]").eachText()).containsExactly("로그인")
        assertThat(form.select("label[for=username]").text()).isEqualTo("아이디")
        assertThat(form.select("label[for=password]").text()).isEqualTo("비밀번호")
        assertThat(form.select("#username[name=username][type=text][autocomplete=username][required]")).hasSize(1)
        assertThat(form.select("#password[name=password][type=password][autocomplete=current-password][required]")).hasSize(1)
        assertThat(form.select("input[type=password][value]")).isEmpty()
        assertThat(page.select("[role=status], [role=alert], form[aria-describedby]")).isEmpty()
        assertThat(html).doesNotContain(FAILED_NOTICE, LOCKED_NOTICE, LOGGED_OUT_NOTICE, "/design-systems/")
    }

    @ParameterizedTest
    @CsvSource("error, $FAILED_NOTICE", "locked, $LOCKED_NOTICE", "logout, $LOGGED_OUT_NOTICE")
    fun `login form describes the outcome and never echoes a password`(
        outcome: String,
        message: String,
    ) {
        val html = mockMvc.renderedPage("/preview/login?$outcome&password=private-input", "login-$outcome")
        val page = Jsoup.parse(html)
        val form = page.expectFirst("main form[method=post]")

        assertThat(page.select("[role=status], [role=alert]").eachText()).containsExactly(message)
        assertThat(page.getElementById(form.attr("aria-describedby"))?.text()).isEqualTo(message)
        assertThat(form.select("input[type=password][value]")).isEmpty()
        assertThat(html).doesNotContain("private-input")
    }

    @ParameterizedTest
    @CsvSource(
        "403, 접근 권한이 없습니다",
        "404, 페이지를 찾을 수 없습니다",
        "4xx, 요청을 처리할 수 없습니다",
        "5xx, 일시적인 오류가 발생했습니다",
    )
    fun `error pages show their own message and no internal detail`(
        name: String,
        message: String,
    ) {
        val html = mockMvc.renderedPage("/preview/error/$name", "error-$name")

        val page = Jsoup.parse(html)
        assertThat(page.select("main h1").eachText()).containsExactly(message)
        assertThat(page.select("main").text()).contains(name.replace('x', '0'))
        assertThat(page.select("form")).isEmpty()
        assertThat(page.select("meta[name=_csrf], meta[name=_csrf_header]")).isEmpty()
        assertThat(html).doesNotContain(INTERNAL_DETAIL)
    }

    @Test
    fun `shared components render through the shell`() {
        val page = Jsoup.parse(mockMvc.renderedPage("/preview/components", "components"))

        val firstLink = page.expectFirst("body a[href]")
        val target = page.expectFirst("main[id][tabindex=-1]")
        assertThat(page.select("meta[name=_csrf]").eachAttr("content")).containsExactly("preview-value")
        assertThat(page.select("meta[name=_csrf_header]").eachAttr("content")).containsExactly("X-Preview")
        assertThat(firstLink.attr("href")).isEqualTo("#${target.id()}")
        assertThat(firstLink.text()).isEqualTo("본문 바로가기")
        assertThat(page.select("header nav[aria-label] a[aria-current=page][href]")).hasSize(1)
        assertThat(page.select("header form[method=post]").eachAttr("action")).containsExactly(logoutAction)
        assertThat(page.select("main [role=status]").eachText()).containsExactly("저장했습니다.", "저장하지 못했습니다.")
        assertThat(page.select("main .ui-empty").text()).contains("항목이 없습니다", "새 항목을 추가하면 여기에 표시됩니다.")
        assertThat(page.select("main .ui-notice-error").eachText()).containsExactly("저장하지 못했습니다.")
        assertThat(page.select("wa-badge, [src^=/design-systems/], [href^=/design-systems/]")).isEmpty()
        assertThat(page.select("main .ui-badge-success").eachText()).containsOnly("완료")
        assertThat(page.select("main .ui-badge-warning").eachText()).containsExactly("대기")
        assertThat(page.select("main .ui-badge-danger").eachText()).containsExactly("실패")
    }
}

@Controller
class UiKitPreviewController {
    @GetMapping("/preview/login")
    fun login(): String = "app/login"

    @GetMapping("/preview/components")
    fun components(model: Model): String {
        model.addAttribute("_csrf", mapOf("token" to "preview-value", "headerName" to "X-Preview"))
        return "preview/components"
    }

    // Carries the attributes Spring Boot exposes to real error views, so leaking any of them fails the test.
    @GetMapping("/preview/error/{name}")
    fun errorPage(
        @PathVariable name: String,
        model: Model,
    ): String {
        model.addAttribute("status", name.replace('x', '0').toInt())
        model.addAttribute("message", INTERNAL_DETAIL)
        model.addAttribute("exception", INTERNAL_DETAIL)
        model.addAttribute("trace", INTERNAL_DETAIL)
        return "error/$name"
    }
}

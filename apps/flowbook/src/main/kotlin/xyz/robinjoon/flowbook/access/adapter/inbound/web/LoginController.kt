package xyz.robinjoon.flowbook.access.adapter.inbound.web

import homelab.admin.login.CentralLogin
import homelab.admin.login.CentralLoginProperties
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.flowbook.application.model.CallerPrincipal

@RestController
class LoginController(
    private val centralLogin: CentralLoginProperties,
) {
    @GetMapping("/login")
    fun login(
        @RequestParam(required = false) error: String?,
        principal: CallerPrincipal?,
        csrf: CsrfToken,
    ): ResponseEntity<String> =
        if (principal == null) {
            HtmlPage.respond(HttpStatus.OK, "로그인", problem(error) + signIn())
        } else {
            HtmlPage.respond(HttpStatus.OK, "로그인했습니다", signedIn(principal.name, csrf))
        }

    private fun problem(error: String?): String =
        when (error) {
            null -> ""
            "not_allowed" -> "<p role=\"alert\">이 GitHub 계정으로는 들어올 수 없습니다.</p>\n"
            else -> "<p role=\"alert\">GitHub 로그인을 마치지 못했습니다. 다시 시도하세요.</p>\n"
        }

    private fun signedIn(
        login: String,
        csrf: CsrfToken,
    ): String =
        """
        <p>${HtmlPage.text(login)} 계정으로 로그인했습니다.</p>
        <form method="post" action="/logout">
        <input type="hidden" name="${csrf.parameterName}" value="${csrf.token}">
        <button>로그아웃</button>
        </form>
        """.trimIndent()

    private fun signIn(): String =
        if (centralLogin.enabled) {
            "<p><a href=\"/oauth2/authorization/${CentralLogin.NAME}\">홈랩 계정으로 로그인</a></p>"
        } else {
            "<p><a href=\"/oauth2/authorization/github\">GitHub으로 로그인</a></p>"
        }
}

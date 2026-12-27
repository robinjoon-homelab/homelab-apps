package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.flowbook.access.application.model.AuthorizationStart
import xyz.robinjoon.flowbook.access.application.model.AuthorizeRequest
import xyz.robinjoon.flowbook.access.application.model.PkceParameters
import xyz.robinjoon.flowbook.access.application.model.TargetParameters
import xyz.robinjoon.flowbook.access.application.port.input.AuthorizationUseCase
import xyz.robinjoon.flowbook.access.domain.InvalidAccessException
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequestId
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import java.net.URI
import java.util.UUID

/** 클라이언트가 연 인가 주소를 확인한 뒤 같은 경로의 승인 화면으로 보낸다. 새로고침해도 인가 요청이 늘지 않는다. */
@RestController
class AuthorizationController(
    private val authorization: AuthorizationUseCase,
) {
    @GetMapping("/oauth/authorize", params = ["!request"])
    fun begin(
        @RequestParam params: Map<String, String>,
        @RequestParam(name = "resource", required = false) resources: List<String>?,
    ): ResponseEntity<String> {
        val request =
            AuthorizeRequest(
                responseType = params["response_type"],
                clientId = params["client_id"],
                redirectUri = params["redirect_uri"],
                state = params["state"],
                pkce = PkceParameters(params["code_challenge"], params["code_challenge_method"]),
                target = TargetParameters(params["scope"], resources.orEmpty()),
            )
        return when (val start = authorization.begin(request)) {
            is AuthorizationStart.Started -> {
                redirect(HttpStatus.FOUND, ReturnPath.approval(start.request.value))
            }

            is AuthorizationStart.RedirectWithError -> {
                redirect(HttpStatus.FOUND, start.location)
            }

            is AuthorizationStart.Rejected -> {
                HtmlPage.respond(HttpStatus.BAD_REQUEST, "연결을 시작할 수 없습니다", "<p>${HtmlPage.text(start.description)}</p>")
            }
        }
    }

    @GetMapping("/oauth/authorize", params = ["request"])
    fun show(
        @RequestParam request: UUID,
        principal: CallerPrincipal?,
        csrf: CsrfToken,
        servletRequest: HttpServletRequest,
    ): ResponseEntity<String> {
        if (principal == null) {
            ReturnPath.remember(servletRequest, ReturnPath.approval(request))
            return redirect(HttpStatus.FOUND, "/login")
        }
        return ApprovalPage.render(authorization.describe(AuthorizationRequestId(request)), csrf)
    }

    @PostMapping("/oauth/authorize")
    fun decide(
        form: ApprovalForm,
        principal: CallerPrincipal,
    ): ResponseEntity<String> {
        val id = AuthorizationRequestId(form.request)
        val location =
            when (form.decision) {
                ApprovalForm.APPROVE -> authorization.approve(principal.caller.login, id, form.grant())
                ApprovalForm.DENY -> authorization.deny(id)
                else -> throw InvalidAccessException("choose approve or deny")
            }
        return redirect(HttpStatus.SEE_OTHER, location)
    }

    private fun redirect(
        status: HttpStatus,
        location: String,
    ): ResponseEntity<String> = ResponseEntity.status(status).location(URI.create(location)).build()
}

package xyz.robinjoon.agentdocs.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.agentdocs.access.application.model.AccessSettings
import xyz.robinjoon.agentdocs.access.application.model.AppExchange
import xyz.robinjoon.agentdocs.access.application.model.AppLogin
import xyz.robinjoon.agentdocs.access.application.model.AppLoginTicket
import xyz.robinjoon.agentdocs.access.application.port.input.AppLoginUseCase
import xyz.robinjoon.agentdocs.access.application.port.input.WebSessionUseCase

@RestController
class AppLoginController(
    private val apps: AppLoginUseCase,
    private val sessions: WebSessionUseCase,
    settings: AccessSettings,
) {
    private val cookie = SessionCookie(settings.issuer.startsWith("https://"))

    // 정상 요청은 OAuth2 필터가 처리한다. 만료되거나 변조된 주소만 여기까지 온다.
    @GetMapping("/oauth2/authorization/github", params = ["app"])
    fun invalidLogin(): ResponseEntity<Void> =
        ResponseEntity
            .status(HttpStatus.FOUND)
            .header("Location", "/login?error=failed")
            .header("Referrer-Policy", "no-referrer")
            .cacheControl(CacheControl.noStore())
            .build()

    @GetMapping("/api/app-login/csrf")
    fun csrf(): ResponseEntity<Void> = ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build()

    @PostMapping("/api/app-login/start", consumes = ["application/json"])
    fun start(
        @RequestBody login: AppLogin,
        request: HttpServletRequest,
    ): ResponseEntity<AppLoginTicket> {
        if (!anonymous(request)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build()
        val ticket = apps.start(login) ?: return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build()
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ticket)
    }

    @PostMapping("/api/app-login/exchange", consumes = ["application/json"])
    fun exchange(
        @RequestBody body: AppExchange,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ): ResponseEntity<Void> {
        if (!anonymous(request)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build()
        response.setHeader("Cache-Control", "no-store")
        val user = apps.exchange(body) ?: return ResponseEntity.badRequest().build()
        cookie.write(response, sessions.start(user))
        return ResponseEntity.noContent().build()
    }

    private fun anonymous(request: HttpServletRequest) =
        request.getHeader("Authorization") == null && request.userPrincipal == null && cookie.read(request) == null
}

package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.Authentication
import org.springframework.security.web.authentication.logout.LogoutHandler
import xyz.robinjoon.flowbook.access.application.port.input.WebSessionUseCase

/** 쿠키만 지우면 복사해 둔 쿠키가 계속 통하므로 서버의 로그인도 끝낸다. */
class SignOutHandler(
    private val sessions: WebSessionUseCase,
    private val cookie: SessionCookie,
) : LogoutHandler {
    override fun logout(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authentication: Authentication?,
    ) {
        cookie.read(request)?.let(sessions::end)
        cookie.clear(response)
    }
}

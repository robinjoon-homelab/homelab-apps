package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.web.filter.OncePerRequestFilter
import xyz.robinjoon.flowbook.access.application.port.input.WebSessionUseCase

class SessionCookieFilter(
    private val sessions: WebSessionUseCase,
    private val cookie: SessionCookie,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        val token = cookie.read(request)
        chain.doFilter(if (token == null) request else signedIn(request, response, token), response)
    }

    private fun signedIn(
        request: HttpServletRequest,
        response: HttpServletResponse,
        token: String,
    ): HttpServletRequest {
        val signedIn = sessions.signedIn(token)
        if (signedIn == null) {
            cookie.clear(response)
            return request
        }
        // 브라우저는 쿠키를 마지막으로 받은 때부터 수명을 센다.
        if (signedIn.renewed) cookie.write(response, token)
        return CallerRequest.authenticate(request, signedIn.caller)
    }
}

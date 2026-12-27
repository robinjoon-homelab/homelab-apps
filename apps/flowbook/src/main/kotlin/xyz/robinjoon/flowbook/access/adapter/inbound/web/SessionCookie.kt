package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseCookie
import xyz.robinjoon.flowbook.access.domain.session.WebSession
import java.time.Duration

/** SameSite는 Lax다. Strict면 GitHub이나 에이전트가 연 주소로 들어올 때 쿠키가 빠져 다시 로그인해야 한다. */
class SessionCookie(
    private val secure: Boolean,
) {
    fun read(request: HttpServletRequest): String? =
        request.cookies
            ?.firstOrNull { it.name == NAME }
            ?.value
            ?.takeIf(String::isNotBlank)

    fun write(
        response: HttpServletResponse,
        token: String,
    ) = set(response, token, WebSession.idleLimit)

    fun clear(response: HttpServletResponse) = set(response, "", Duration.ZERO)

    private fun set(
        response: HttpServletResponse,
        value: String,
        maxAge: Duration,
    ) {
        val cookie =
            ResponseCookie
                .from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build()
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString())
    }

    private companion object {
        const val NAME = "web_session"
    }
}

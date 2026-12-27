package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseCookie
import xyz.robinjoon.flowbook.access.domain.session.WebSession
import java.time.Duration

/**
 * SameSite는 Lax다. Strict면 GitHub이나 에이전트가 연 주소로 들어올 때 쿠키가 빠져 다시 로그인해야 한다. https에서는
 * 이름을 __Host-로 시작해서 같은 상위 도메인의 다른 앱이 이 쿠키를 심지 못하게 한다.
 */
class SessionCookie(
    private val secure: Boolean,
) {
    private val name = if (secure) "__Host-web_session" else "web_session"

    fun read(request: HttpServletRequest): String? =
        request.cookies
            ?.firstOrNull { it.name == name }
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
                .from(name, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build()
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString())
    }
}

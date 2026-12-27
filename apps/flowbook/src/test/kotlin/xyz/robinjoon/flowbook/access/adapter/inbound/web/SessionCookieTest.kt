package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.mock.web.MockHttpServletResponse

class SessionCookieTest {
    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `쿠키는 스크립트와 다른 사이트의 양식에서 쓸 수 없고 https에서는 암호화된 연결로만 보낸다`(secure: Boolean) {
        val response = MockHttpServletResponse()

        SessionCookie(secure).write(response, "session_token")

        val attributes = requireNotNull(response.getHeader("Set-Cookie")).split("; ")
        val name = if (secure) "__Host-web_session" else "web_session"
        assertThat(attributes).contains("$name=session_token", "HttpOnly", "SameSite=Lax", "Path=/", "Max-Age=2592000")
        assertThat("Secure" in attributes).isEqualTo(secure)
    }
}

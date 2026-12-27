package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.AuthenticationEntryPoint
import xyz.robinjoon.flowbook.access.application.model.AccessSettings

/** MCP 클라이언트는 이 헤더에서 메타데이터 위치를 읽어 인가 서버를 찾는다(RFC 9728 5.1). */
class ApiAuthenticationEntryPoint(
    settings: AccessSettings,
) : AuthenticationEntryPoint {
    private val challenge =
        "Bearer resource_metadata=\"${settings.issuer}/.well-known/oauth-protected-resource/mcp\", " +
            "scope=\"${OAuthScopes.all.joinToString(" ")}\""

    override fun commence(
        request: HttpServletRequest,
        response: HttpServletResponse,
        exception: AuthenticationException,
    ) {
        response.status = HttpServletResponse.SC_UNAUTHORIZED
        response.setHeader("WWW-Authenticate", challenge)
        response.contentType = "application/problem+json"
        response.writer.write("""{"title":"Unauthorized","status":401,"detail":"Sign in or connect through MCP OAuth."}""")
    }
}

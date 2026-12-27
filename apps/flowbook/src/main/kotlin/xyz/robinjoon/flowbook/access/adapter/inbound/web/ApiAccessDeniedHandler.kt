package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.web.access.AccessDeniedHandler

/** 로그인한 사람은 모두 소유자라서 여기까지 오는 요청은 다른 사이트가 보냈거나 CSRF 토큰이 틀린 것뿐이다. */
class ApiAccessDeniedHandler : AccessDeniedHandler {
    override fun handle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        exception: AccessDeniedException,
    ) {
        response.status = HttpServletResponse.SC_FORBIDDEN
        response.contentType = "application/problem+json"
        response.writer.write(
            """{"title":"Forbidden","status":403,"detail":"Send this request from this site with a current CSRF token."}""",
        )
    }
}

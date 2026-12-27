package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.web.filter.OncePerRequestFilter

/** 형제 서브도메인의 요청에는 SameSite 쿠키도 붙는다. 그래서 상태를 바꾸는 요청은 이 사이트의 화면이 보냈는지 직접 확인한다. */
class SameOriginFilter(
    private val origin: String,
    private val denied: AccessDeniedHandler,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        if (request.method in readOnly || request.getHeader(HttpHeaders.ORIGIN) == origin) {
            chain.doFilter(request, response)
        } else {
            denied.handle(request, response, AccessDeniedException("the request did not come from this site"))
        }
    }

    private companion object {
        val readOnly = setOf("GET", "HEAD", "OPTIONS", "TRACE")
    }
}

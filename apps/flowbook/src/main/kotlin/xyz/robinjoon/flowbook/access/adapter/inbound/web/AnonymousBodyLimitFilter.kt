package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.util.ContentCachingRequestWrapper

/**
 * 인증하지 않은 요청의 본문은 64KB까지만 읽는다. 인증 필터 뒤에 둬야 한다.
 *
 * 길이를 밝히지 않은 본문은 읽는 도중에 끊는다. 서블릿 컨테이너가 직접 읽는 두 형식은 여기서 셀 수 없다. 양식은
 * server.tomcat.max-http-form-post-size가 같은 크기로 끊고, 파일 올리기는 로그인 없이 받는 곳이 없어서 거절한다.
 */
class AnonymousBodyLimitFilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        when {
            SecurityContextHolder.getContext().authentication is CallerAuthentication -> chain.doFilter(request, response)
            request.contentLengthLong > MAX_BYTES -> response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE)
            request.isMultipart() -> response.sendError(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE)
            else -> chain.doFilter(LimitedRequest(request), response)
        }
    }

    private class LimitedRequest(
        request: HttpServletRequest,
    ) : ContentCachingRequestWrapper(request, MAX_BYTES) {
        override fun handleContentOverflow(contentCacheLimit: Int): Unit = throw ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE)
    }

    private companion object {
        const val MAX_BYTES = 64 * 1024
    }
}

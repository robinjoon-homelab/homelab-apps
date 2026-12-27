package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.util.matcher.RequestMatcher
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.util.ContentCachingRequestWrapper

/**
 * 인증하지 않은 요청과 로그인 없이 열린 /oauth 아래의 요청은 메서드와 관계없이 본문을 64KB까지만 읽는다. /oauth에는
 * 에이전트 토큰을 붙여도 한도가 풀리지 않는다. 인증 필터 뒤에 둬야 한다. [larger]는 로그인 없이 큰 본문을 받는 자리와 그
 * 한도다.
 *
 * 길이를 밝히지 않은 본문은 읽는 도중에 끊는다. 서블릿 컨테이너가 직접 읽는 두 형식은 여기서 셀 수 없다. 양식은
 * server.tomcat.max-http-form-post-size가 같은 크기로 끊고, 파일 올리기는 로그인 없이 받는 곳이 없어서 거절한다.
 */
class BodyLimitFilter(
    private val larger: Pair<RequestMatcher, Int>? = null,
) : OncePerRequestFilter() {
    // 주소를 글자로 비교하면 /%6Fauth처럼 인코딩한 경로가 빠져나간다.
    private val alwaysLimited = PathPatternRequestMatcher.withDefaults().matcher("/oauth/**")

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        val limit = larger?.takeIf { (path) -> path.matches(request) }?.second
        when {
            limit == null && isUnlimited(request) -> chain.doFilter(request, response)
            request.contentLengthLong > (limit ?: MAX_BYTES) -> response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE)
            request.isMultipart() -> response.sendError(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE)
            else -> chain.doFilter(LimitedRequest(request, limit ?: MAX_BYTES), response)
        }
    }

    private fun isUnlimited(request: HttpServletRequest): Boolean =
        SecurityContextHolder.getContext().authentication is CallerAuthentication && !alwaysLimited.matches(request)

    private class LimitedRequest(
        request: HttpServletRequest,
        limit: Int,
    ) : ContentCachingRequestWrapper(request, limit) {
        override fun handleContentOverflow(contentCacheLimit: Int): Unit = throw ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE)
    }

    private companion object {
        const val MAX_BYTES = 64 * 1024
    }
}

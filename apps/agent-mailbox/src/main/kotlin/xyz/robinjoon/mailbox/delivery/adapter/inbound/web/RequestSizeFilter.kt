package xyz.robinjoon.mailbox.delivery.adapter.inbound.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

private const val MAX_BODY_BYTES = 16L * 1024
private const val MAX_DIRECTORY_BYTES = 1024L * 1024
private const val MAX_DRAIN_BYTES = 64L * 1024

@Component
class RequestSizeFilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val length = request.contentLengthLong
        val transferEncoded = request.getHeader("Transfer-Encoding") != null
        // 여러 프로젝트의 목록은 한 요청으로 교체해 일부만 노출되는 것을 막는다.
        val directory = request.method == "POST" && request.requestURI == "/v1/relay/sessions"
        val limit = if (directory) MAX_DIRECTORY_BYTES else MAX_BODY_BYTES
        if (transferEncoded || length > limit) {
            // Drain small fixed uploads so a connection reset does not hide the 413.
            if (!transferEncoded && length <= MAX_DRAIN_BYTES) {
                request.inputStream.skipNBytes(length)
            }
            response.status = 413
            return
        }
        response.setHeader("Cache-Control", "no-store")
        filterChain.doFilter(request, response)
    }
}

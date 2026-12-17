package xyz.robinjoon.mailbox.delivery.adapter.inbound.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

private const val MAX_BODY_BYTES = 16L * 1024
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
        if (transferEncoded || length > MAX_BODY_BYTES) {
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

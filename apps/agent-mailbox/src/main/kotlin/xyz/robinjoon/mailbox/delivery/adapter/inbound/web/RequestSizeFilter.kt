package xyz.robinjoon.mailbox.delivery.adapter.inbound.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

@Component
class RequestSizeFilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        // Reject streams of unknown size before Jackson allocates the request.
        if (request.contentLengthLong > 16384 || request.getHeader("Transfer-Encoding") != null) {
            response.status = 413
            return
        }
        response.setHeader("Cache-Control", "no-store")
        filterChain.doFilter(request, response)
    }
}

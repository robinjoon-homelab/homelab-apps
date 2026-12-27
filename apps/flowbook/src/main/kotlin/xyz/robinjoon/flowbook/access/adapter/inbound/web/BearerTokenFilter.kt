package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.web.filter.OncePerRequestFilter
import xyz.robinjoon.flowbook.access.application.port.input.AgentCallerUseCase

/** 모르는 토큰이면 요청자를 싣지 않는다. 거절은 뒤의 인가 필터가 한다. */
class BearerTokenFilter(
    private val callers: AgentCallerUseCase,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        val caller = tokenOf(request)?.let(callers::callerFor)
        chain.doFilter(if (caller == null) request else CallerRequest.authenticate(request, caller), response)
    }

    private fun tokenOf(request: HttpServletRequest): String? =
        request
            .getHeader("Authorization")
            ?.takeIf { it.startsWith(PREFIX, ignoreCase = true) }
            ?.substring(PREFIX.length)
            ?.trim()

    private companion object {
        const val PREFIX = "Bearer "
    }
}

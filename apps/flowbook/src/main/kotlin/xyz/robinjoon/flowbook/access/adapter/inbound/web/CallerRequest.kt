package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.core.context.SecurityContextImpl
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerPrincipal

/**
 * Spring Security는 요청의 principal로 자기 인증 객체를 준다. 다른 업무 영역이 보안 구현을 몰라도 요청자를 읽도록
 * [CallerPrincipal]을 그대로 준다.
 */
internal class CallerRequest private constructor(
    request: HttpServletRequest,
    private val caller: CallerPrincipal,
) : HttpServletRequestWrapper(request) {
    override fun getUserPrincipal(): CallerPrincipal = caller

    companion object {
        fun authenticate(
            request: HttpServletRequest,
            caller: Caller,
        ): HttpServletRequest {
            val principal = CallerPrincipal(caller)
            SecurityContextHolder.getContextHolderStrategy().context = SecurityContextImpl(CallerAuthentication(principal))
            return CallerRequest(request, principal)
        }
    }
}

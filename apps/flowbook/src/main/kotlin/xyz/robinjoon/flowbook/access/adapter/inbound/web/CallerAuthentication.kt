package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.springframework.security.authentication.AbstractAuthenticationToken
import xyz.robinjoon.flowbook.application.model.CallerPrincipal

/** 무엇을 할 수 있는지는 각 업무 영역이 요청자를 보고 정하므로 Spring Security의 권한은 만들지 않는다. */
class CallerAuthentication(
    private val caller: CallerPrincipal,
) : AbstractAuthenticationToken(emptyList()) {
    init {
        isAuthenticated = true
    }

    override fun getPrincipal(): CallerPrincipal = caller

    override fun getCredentials(): Any? = null
}

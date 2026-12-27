package xyz.robinjoon.flowbook.application.model

import java.security.Principal

/** 인증에 성공한 요청에 [Caller]를 싣는다. */
data class CallerPrincipal(
    val caller: Caller,
) : Principal {
    override fun getName(): String = caller.login
}

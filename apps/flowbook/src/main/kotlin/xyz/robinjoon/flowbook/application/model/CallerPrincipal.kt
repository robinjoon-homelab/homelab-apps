package xyz.robinjoon.flowbook.application.model

import java.security.Principal

data class CallerPrincipal(
    val caller: Caller,
) : Principal {
    override fun getName(): String = caller.login
}

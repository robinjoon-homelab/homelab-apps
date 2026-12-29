package xyz.robinjoon.tosstrading.trading.adapter.inbound.web

import homelab.admin.login.CentralLoginProperties
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping

@Controller
internal class AdminLoginController(
    private val centralLogin: CentralLoginProperties,
) {
    @GetMapping("/login")
    fun login(): String = if (centralLogin.enabled) "app/central-login" else "app/login"
}

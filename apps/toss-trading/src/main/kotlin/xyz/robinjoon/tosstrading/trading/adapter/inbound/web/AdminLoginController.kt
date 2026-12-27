package xyz.robinjoon.tosstrading.trading.adapter.inbound.web

import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping

@Controller
internal class AdminLoginController {
    @GetMapping("/login")
    fun login(): String = "app/login"
}

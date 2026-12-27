package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.flowbook.application.model.CallerPrincipal

@RestController
class MeController {
    @GetMapping("/api/me")
    fun me(principal: CallerPrincipal): MeResponse = MeResponse(principal.caller.login)
}

data class MeResponse(
    val login: String,
)

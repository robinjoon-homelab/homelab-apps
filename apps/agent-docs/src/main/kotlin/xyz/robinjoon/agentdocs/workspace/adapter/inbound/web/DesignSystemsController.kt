package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.security.Principal

@RestController
class DesignSystemsController(
    private val systems: DesignSystems,
) {
    @GetMapping("/api/design-systems")
    fun read(
        @RequestParam(required = false) systemId: String?,
        @RequestParam(required = false) version: String?,
        @RequestParam(required = false) component: String?,
        principal: Principal?,
    ): Map<String, Any> {
        CallerAccess.of(principal)
        return systems.read(systemId, version, component)
    }
}

package com.example.template.homelab.adapter.inbound.web

import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping

@Controller
class HomelabAdapterPageController {
    @GetMapping("/admin/adapters")
    fun page(): String = "admin/homelab-adapters"
}

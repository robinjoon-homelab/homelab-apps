package com.example.template.homelab.adapter.inbound.web

import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping

@Controller
class HomelabRequestPageController {
    @GetMapping("/admin/requests")
    fun page(): String = "admin/homelab-requests"
}

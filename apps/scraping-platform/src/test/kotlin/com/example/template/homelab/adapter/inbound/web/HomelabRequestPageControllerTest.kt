package com.example.template.homelab.adapter.inbound.web

import com.example.template.support.web.pageMockMvc
import com.example.template.support.web.renderedPage
import org.assertj.core.api.Assertions.assertThat
import org.jsoup.Jsoup
import org.junit.jupiter.api.Test

class HomelabRequestPageControllerTest {
    @Test
    fun `recent requests uses the current admin menu and read API`() {
        val html = pageMockMvc(HomelabRequestPageController()).renderedPage("/admin/requests", "homelab-requests")
        val page = Jsoup.parse(html)
        assertThat(page.select("nav a[aria-current=page]").attr("href")).isEqualTo("/admin/requests")
        assertThat(page.select("#homelab-requests").attr("data-api")).isEqualTo("/admin/requests/data")
        assertThat(page.select("script[type=module]").attr("src")).isEqualTo("/app/homelab-requests.js")
    }
}

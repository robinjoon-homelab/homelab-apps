package com.example.template.homelab.adapter.inbound.web

import com.example.template.support.web.pageMockMvc
import com.example.template.support.web.renderedPage
import org.assertj.core.api.Assertions.assertThat
import org.jsoup.Jsoup
import org.junit.jupiter.api.Test

class HomelabAdapterPageControllerTest {
    @Test
    fun `management page connects its script and protected API`() {
        val html = pageMockMvc(HomelabAdapterPageController()).renderedPage("/admin/adapters", "homelab-adapters")
        val page = Jsoup.parse(html)
        assertThat(page.select("#homelab").attr("data-api")).isEqualTo("/admin/adapters/data")
        assertThat(page.select("script[type=module]").attr("src")).isEqualTo("/app/homelab.js")
        assertThat(page.select("nav a[aria-current=page]").text()).isEqualTo("어댑터 관리")
        assertThat(page.select("nav a").eachAttr("href")).containsExactly("/admin/adapters", "/admin/requests")
    }
}

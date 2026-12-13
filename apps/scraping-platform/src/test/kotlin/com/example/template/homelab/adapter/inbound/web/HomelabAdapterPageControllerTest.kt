package com.example.template.homelab.adapter.inbound.web

import homelab.thymeleaf.pageMockMvc
import homelab.thymeleaf.renderedPage
import org.assertj.core.api.Assertions.assertThat
import org.jsoup.Jsoup
import org.junit.jupiter.api.Test

class HomelabAdapterPageControllerTest {
    @Test
    fun `management page connects its script and protected API`() {
        val html = pageMockMvc(HomelabAdapterPageController()).renderedPage("/admin/adapters", "homelab-adapters")
        val page = Jsoup.parse(html)
        assertThat(page.select("#homelab").attr("data-api")).isEqualTo("/admin/adapters/data")
        val system = "/design-systems/homelab/0.2.0"
        assertThat(page.select("script[type=module]").eachAttr("src")).containsExactly("$system/index.js", "/app/homelab.js")
        assertThat(page.select("head link[rel=stylesheet]").eachAttr("href")).containsOnlyOnce("$system/homelab.css")
        assertThat(page.select(".hl-theme #active-badge wa-badge[variant=success] .ui-badge").text()).isEqualTo("활성")
        assertThat(page.select(".hl-theme #inactive-badge wa-badge[variant=neutral] .ui-badge").text()).isEqualTo("비활성")
        assertThat(page.select("nav a[aria-current=page]").text()).isEqualTo("어댑터 관리")
        assertThat(page.select("nav a").eachAttr("href")).containsExactly("/admin/adapters", "/admin/requests")
        assertThat(page.select("main h1").text()).isEqualTo("어댑터 목록")
        assertThat(page.select("main [role=status]").text()).contains("불러오는 중")
        assertThat(page.select("main [aria-busy=true]")).isNotEmpty()
        assertThat(page.select("main [data-requests]").attr("data-requests")).isEqualTo("/admin/requests")
        assertThat(page.select("main textarea, main input[type=password]")).isEmpty()
    }
}

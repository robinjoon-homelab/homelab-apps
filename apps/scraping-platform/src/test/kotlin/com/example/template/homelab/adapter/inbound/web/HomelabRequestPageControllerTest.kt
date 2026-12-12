package com.example.template.homelab.adapter.inbound.web

import homelab.thymeleaf.pageMockMvc
import homelab.thymeleaf.renderedPage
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
        assertThat(page.select("main [role=status]").text()).contains("불러오는 중")
        assertThat(page.select("main").text()).contains("300건", "20건")
        assertThat(page.select("main select").eachAttr("name")).containsExactly("adapterId", "status")
        assertThat(page.select("select[name=status] option").map { it.attr("value") to it.text() })
            .containsExactly(
                "" to "전체 상태",
                "PENDING" to "출력 대기",
                "RETRYING" to "재시도 중",
                "STORED" to "저장 완료",
                "FAILED" to "처리 실패",
            )
        assertThat(page.select("th[scope=col]").eachText())
            .containsExactly("수신 시각", "어댑터 · 경로", "수신 응답", "처리 상태", "단계와 사유", "요청 ID", "상세")
        assertThat(page.select("th[aria-sort=descending]").text()).isEqualTo("수신 시각")
        assertThat(page.select("main section[tabindex=0]").attr("aria-label")).contains("최근 요청")
        assertThat(page.select("main form")).isEmpty()
    }

    @Test
    fun `detail starts with a read-only loading state and no filter or request data`() {
        val path = "/admin/requests?requestId=70df32f3-c786-4422-870c-35acc5790da8&status=FAILED&page=2"
        val page = Jsoup.parse(pageMockMvc(HomelabRequestPageController()).renderedPage(path, "homelab-request-detail"))

        assertThat(page.title()).contains("요청 상세")
        assertThat(page.select("main h1").text()).isEqualTo("요청 상세")
        assertThat(page.select("main [role=status]").text()).contains("불러오는 중")
        assertThat(page.select("main [aria-busy=true]")).isNotEmpty()
        assertThat(page.select("main form, main select, main table, main pre")).isEmpty()
    }
}

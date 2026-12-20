package xyz.robinjoon.agentdocs.adapter.inbound.web

import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders

class WebAppControllerTest {
    @Test
    fun `기존 홈 화면 바로가기는 쿼리와 무관하게 홈으로 이동한다`() {
        val mvc = MockMvcBuilders.standaloneSetup(WebAppController()).build()
        for (path in listOf("/m", "/m/")) {
            mvc
                .perform(get(path).param("next", "https://example.org"))
                .andExpect(status().isFound)
                .andExpect(redirectedUrl("/"))
        }
    }
}

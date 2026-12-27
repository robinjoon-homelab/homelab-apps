package xyz.robinjoon.tosstrading.config

import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.context.WebApplicationContext

@SpringJUnitWebConfig(AdminSecurityProbeConfig::class)
@TestPropertySource(properties = ["app.admin.username=", "app.admin.password="])
class AdminSecurityClosedChainTest
    @Autowired
    constructor(
        context: WebApplicationContext,
    ) {
        private val mockMvc = securedMockMvc(context)

        @ParameterizedTest
        @ValueSource(strings = ["/", "/login", "/settings"])
        fun `계정 미설정 시 기존 운영자 세션도 접근할 수 없다`(path: String) {
            mockMvc.perform(get(path)).andExpect(status().isForbidden)
            mockMvc.perform(get(path).with(user("operator").roles("ADMIN"))).andExpect(status().isForbidden)
        }

        @Test
        fun `계정 미설정 시 로그인과 변경을 막고 상태 검사는 허용한다`() {
            mockMvc.perform(formLogin("/login")).andExpect(status().isForbidden)
            mockMvc.perform(post("/settings").with(user("operator").roles("ADMIN")).with(csrf())).andExpect(status().isForbidden)
            mockMvc.perform(get("/actuator/health")).andExpect(status().isOk)
        }
    }

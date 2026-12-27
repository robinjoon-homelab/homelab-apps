package xyz.robinjoon.flowbook

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.restdocs.test.autoconfigure.AutoConfigureRestDocs
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import xyz.robinjoon.flowbook.support.TestDatabase

@SpringBootTest(useMainMethod = SpringBootTest.UseMainMethod.ALWAYS)
@AutoConfigureMockMvc
@AutoConfigureRestDocs
class StartupTest
    @Autowired
    constructor(
        private val mvc: MockMvc,
    ) {
        @Test
        fun `스키마를 적용하고 시작해 상태 확인에 답한다`() {
            mvc
                .perform(get("/actuator/health"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.status").value("UP"))
                .andDo(document("health"))
        }

        @Test
        fun `로그인을 만들기 전에는 상태 확인 말고 아무것도 열지 않는다`() {
            mvc.perform(get("/")).andExpect(status().isUnauthorized)
            mvc.perform(get("/docs/index.html")).andExpect(status().isUnauthorized)
            mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized)
            mvc.perform(get("/mcp")).andExpect(status().isUnauthorized)
        }

        companion object {
            @JvmStatic
            @DynamicPropertySource
            fun database(registry: DynamicPropertyRegistry) = TestDatabase.register(registry)
        }
    }

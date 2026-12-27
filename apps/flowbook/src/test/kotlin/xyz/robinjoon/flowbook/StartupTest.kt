package xyz.robinjoon.flowbook

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.restdocs.test.autoconfigure.AutoConfigureRestDocs
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import xyz.robinjoon.flowbook.support.PostgresConfig

@SpringBootTest(useMainMethod = SpringBootTest.UseMainMethod.ALWAYS)
@AutoConfigureMockMvc
@AutoConfigureRestDocs
@Import(PostgresConfig::class)
class StartupTest
    @Autowired
    constructor(
        private val mvc: MockMvc,
    ) {
        @Test
        fun `시작하면 상태 확인에 답한다`() {
            mvc
                .perform(get("/actuator/health"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.status").value("UP"))
                .andDo(document("health"))
        }

        @Test
        fun `로그인하지 않으면 API 문서와 다른 상태 정보를 볼 수 없다`() {
            mvc.perform(get("/")).andExpect(status().isUnauthorized)
            mvc.perform(get("/docs/index.html")).andExpect(status().isUnauthorized)
            mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized)
        }
    }

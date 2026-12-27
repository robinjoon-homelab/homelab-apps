package xyz.robinjoon.flowbook.config

import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

/** 누가 열 수 있는지는 보안 설정이 정한다. 여기서는 어떤 파일과 헤더를 주는지만 본다. */
@SpringBootTest(classes = [WebPageConfig::class])
@ImportAutoConfiguration(DispatcherServletAutoConfiguration::class, WebMvcAutoConfiguration::class)
@AutoConfigureMockMvc(addFilters = false)
class WebPageConfigTest
    @Autowired
    constructor(
        private val mvc: MockMvc,
    ) {
        @ParameterizedTest
        @ValueSource(strings = ["/spaces/memo", "/spaces/memo/kit", "/flows/f1", "/flows/f1/versions", "/connections"])
        fun `화면 주소를 직접 열면 화면 파일로 넘긴다`(path: String) {
            mvc.perform(get(path)).andExpect(status().isOk).andExpect(forwardedUrl("/index.html"))
        }

        @Test
        fun `없는 주소와 API는 화면 파일로 가리지 않는다`() {
            mvc.perform(get("/api/unknown")).andExpect(status().isNotFound)
            mvc.perform(get("/assets/gone.js")).andExpect(status().isNotFound)
        }

        @Test
        fun `화면 파일은 인라인 코드와 외부 주소를 막고 매번 다시 확인하게 한다`() {
            mvc
                .perform(get("/index.html"))
                .andExpect(status().isOk)
                .andExpect(content().string(containsString("test page")))
                .andExpect(header().string("Cache-Control", "no-cache"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")))
                .andExpect(header().string("Content-Security-Policy", not(containsString("unsafe"))))
        }

        @Test
        fun `이름에 해시가 든 파일은 오래 보관하게 한다`() {
            mvc
                .perform(get("/assets/app-0000.js"))
                .andExpect(status().isOk)
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
        }
    }

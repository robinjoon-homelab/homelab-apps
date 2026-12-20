package com.example.template.config

import com.example.template.homelab.adapter.inbound.web.AdapterJson
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.application.port.input.RequestHistoryUseCase
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

@WebMvcTest(properties = ["app.admin.username=", "app.admin.password="])
@Import(AdminSecurityConfig::class, ApplicationConfig::class, AdapterJson::class)
class ScrapingRoutesTest
    @Autowired
    constructor(
        private val routes: RequestMappingHandlerMapping,
        private val mvc: MockMvc,
    ) {
        @Test
        fun `no example controller remains behind the security filters`() {
            val removed = listOf("/api/todos", "/api/offers", "/api/orders", "/api/inventory/items", "/admin/todos")
            val paths = routes.handlerMethods.keys.flatMap { it.patternValues }

            assertThat(paths).contains("/admin/adapters/data", "/admin/requests/data")
            assertThat(paths).noneMatch { path -> removed.any { path == it || path.startsWith("$it/") } }
        }

        @ParameterizedTest
        @ValueSource(strings = ["/api/todos", "/api/offers/1", "/api/orders", "/api/inventory/items/sku"])
        fun `removed API paths return a not found problem even for browsers`(path: String) {
            mvc
                .perform(get(path).accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound)
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.instance").doesNotHaveJsonPath())
        }

        @TestConfiguration(proxyBeanMethods = false)
        class Ports {
            @Bean
            fun adapters(): AdapterUseCase = mockk()

            @Bean
            fun requests(): RequestHistoryUseCase = mockk()
        }
    }

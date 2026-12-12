package com.example.template.adapter.inbound.web

import com.example.template.homelab.adapter.inbound.web.AdapterJson
import com.example.template.homelab.adapter.inbound.web.HomelabAdapterController
import com.example.template.homelab.adapter.inbound.web.HomelabAdapterExceptionHandler
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import tools.jackson.databind.json.JsonMapper

class ApiExceptionHandlerTest {
    private val mvc =
        MockMvcBuilders
            .standaloneSetup(HomelabAdapterController(mockk(), AdapterJson(JsonMapper.builder().findAndAddModules().build())))
            .setControllerAdvice(ApiExceptionHandler(), HomelabAdapterExceptionHandler())
            .build()

    @ParameterizedTest
    @ValueSource(strings = [MediaType.APPLICATION_JSON_VALUE, "text/html,*/*;q=0.8"])
    fun `unsupported method returns a problem before controller selection`(accept: String) {
        mvc
            .perform(delete("/admin/adapters/data").header("Accept", accept))
            .andExpect(status().isMethodNotAllowed)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Method Not Allowed"))
            .andExpect(jsonPath("$.status").value(405))
            .andExpect(jsonPath("$.detail").value("Method 'DELETE' is not supported."))
            .andExpect(jsonPath("$.instance").value("/admin/adapters/data"))
    }

    @Test
    fun `adapter settings keep their specific error even when the global advice is present`() {
        mvc
            .perform(post("/admin/adapters/data").contentType(MediaType.APPLICATION_JSON).content("{"))
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("보낸 설정의 형식과 필수값을 확인하세요."))
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.instance").value("/admin/adapters/data"))
    }
}

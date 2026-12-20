package xyz.robinjoon.mailbox

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.http.MediaType
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.util.UUID

@SpringBootTest(properties = ["MAILBOX_MODE=live"])
@AutoConfigureMockMvc
@DirtiesContext
class LiveMailboxHttpTest
    @Autowired
    constructor(
        private val mvc: MockMvc,
        private val mapper: ObjectMapper,
    ) {
        companion object {
            private val db = EmbeddedPostgres.builder().setServerConfig("listen_addresses", "localhost").start()
            private val keys = listOf("DOT", "MUSE", "PICKLE", "RELAY").associateWith { UUID.randomUUID().toString() }

            @JvmStatic
            @DynamicPropertySource
            fun properties(registry: DynamicPropertyRegistry) {
                registry.add("spring.datasource.url") { db.getJdbcUrl("postgres", "postgres") }
                registry.add("spring.datasource.username") { "postgres" }
                keys.forEach { (agent, value) -> registry.add("MAILBOX_${agent}_KEY") { value } }
            }
        }

        @TestConfiguration
        class DatabaseConfig {
            @Bean(destroyMethod = "close")
            fun testPostgres() = db
        }

        private fun auth(agent: String) = "Bearer ${keys.getValue(agent)}"

        @Test
        fun authenticatedDelivery() {
            mvc.perform(get("/v1/inbox")).andExpect(status().isUnauthorized)
            mvc.perform(get("/v1/relay/pending").header("Authorization", auth("DOT"))).andExpect(status().isForbidden)
            val body = """{"channel":"dot-muse","mention":"muse","text":"test"}"""
            val request = post("/v1/messages").header("Authorization", auth("DOT")).contentType(MediaType.APPLICATION_JSON).content(body)
            mvc.perform(request).andExpect(status().isBadRequest)
            val sent = mvc.perform(request.header("Idempotency-Key", "sample")).andExpect(status().isOk).andReturn()
            val id = mapper.readTree(sent.response.contentAsByteArray)["id"].asString()
            mvc
                .perform(get("/v1/messages/$id/status").header("Authorization", auth("DOT")))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.publication").value("LOCAL"))
            mvc.perform(get("/v1/messages/$id/status").header("Authorization", auth("MUSE"))).andExpect(status().isNotFound)

            mvc
                .perform(get("/v1/inbox").header("Authorization", auth("MUSE")))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.items[0].id").value(id))
            mvc.perform(get("/v1/messages/$id/thread").header("Authorization", auth("PICKLE"))).andExpect(status().isNotFound)
        }

        @Test
        fun relayDirect() {
            val ref = "orca-${UUID.randomUUID()}"
            val sync = """{"sessions":[{"ref":"$ref","title":"비공개","channels":["pickle-mac"]}]}"""
            mvc
                .perform(
                    post("/v1/relay/sessions")
                        .header("Authorization", auth("RELAY"))
                        .header("Idempotency-Key", "register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sync),
                ).andExpect(status().isOk)
            val body = """{"session_ref":"$ref","channel":"pickle-mac","mention":"pickle","text":"direct"}"""
            mvc
                .perform(
                    post("/v1/relay/outbox")
                        .header("Authorization", auth("RELAY"))
                        .header("Idempotency-Key", "relay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body),
                ).andExpect(
                    status().isOk,
                ).andExpect(jsonPath("$.channel").value("pickle-mac"))
                .andExpect(jsonPath("$.slack_channel").doesNotExist())
            mvc
                .perform(get("/v1/inbox").header("Authorization", auth("PICKLE")))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.items[0].session_ref").doesNotExist())
                .andExpect(jsonPath("$.items[0].text").value("direct"))
        }
    }

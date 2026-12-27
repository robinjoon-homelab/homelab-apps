package xyz.robinjoon.tosstrading.config

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.view
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

@SpringBootTest(properties = ["spring.profiles.active=prod"])
@AutoConfigureMockMvc
@DirtiesContext
class ApplicationStartupTest
    @Autowired
    constructor(
        private val mvc: MockMvc,
    ) {
        companion object {
            private val db =
                EmbeddedPostgres
                    .builder()
                    .setServerConfig("listen_addresses", "localhost")
                    .setServerConfig("unix_socket_directories", "")
                    .start()
            private val key = Base64.getEncoder().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
            private val password = UUID.randomUUID().toString()

            @JvmStatic
            @DynamicPropertySource
            fun configuration(registry: DynamicPropertyRegistry) {
                registry.add("spring.datasource.url") { db.getJdbcUrl("postgres", "postgres") }
                registry.add("spring.datasource.username") { "postgres" }
                registry.add("spring.datasource.password") { "" }
                registry.add("app.admin.username") { "operator" }
                registry.add("app.admin.password") { password }
                registry.add("app.encryption-key") { key }
            }
        }

        @TestConfiguration(proxyBeanMethods = false)
        class DatabaseConfig {
            @Bean(destroyMethod = "close")
            fun postgres() = db
        }

        @Test
        fun `운영 빈 구성과 마이그레이션으로 기동해 초기 계좌를 열 수 있다`() {
            mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk).andExpect(jsonPath("$.status").value("UP"))
            mvc.perform(get("/").with(user("operator").roles("ADMIN"))).andExpect(status().isOk).andExpect(view().name("dashboard"))
        }
    }

package homelab.samples.architecture.config

import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.core.env.Environment
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import javax.sql.DataSource

@SpringBootTest(useMainMethod = SpringBootTest.UseMainMethod.ALWAYS)
@AutoConfigureMockMvc
class SampleStartupTest
    @Autowired
    constructor(
        private val environment: Environment,
        private val dataSource: DataSource,
        private val flyway: Flyway,
        private val mvc: MockMvc,
    ) {
        @Test
        fun `external profile network and database settings cannot redirect the sample`() {
            assertThat(environment.activeProfiles).doesNotContain("prod")
            assertThat(environment.getProperty("server.address")).isEqualTo("127.0.0.1")
            assertThat(environment.getProperty("server.port")).isEqualTo("9090")
            val url = dataSource.connection.use { it.metaData.url }
            assertThat(url).startsWith("jdbc:h2:mem:architecture-")
            val migrationUrl =
                flyway.configuration.dataSource.connection
                    .use { it.metaData.url }
            assertThat(migrationUrl).isEqualTo(url)
            val migrations = flyway.info().applied()
            assertThat(migrations.map { it.version.version }).containsExactly("1", "2", "3", "4")
            assertThat(migrations.map { it.checksum }).containsExactly(-226290186, -1138626716, -1238978682, 687398221)
        }

        @Test
        fun `a local form needs CSRF and redirects to the example page`() {
            mvc.perform(get("/")).andExpect(redirectedUrl("/admin/todos"))
            mvc.perform(post("/admin/todos").param("title", "unchecked")).andExpect(status().isForbidden)
            mvc.perform(post("/admin/todos").param("title", "checked").with(csrf())).andExpect(redirectedUrl("/admin/todos"))
        }

        @ParameterizedTest
        @ValueSource(strings = ["/admin/todos", "/api/todos", "/docs/index.html"])
        fun `a foreign host cannot use local pages or APIs`(path: String) {
            mvc.perform(get("http://foreign.invalid$path")).andExpect(status().isForbidden)
        }

        @Test
        fun `a browser cannot submit cross site but the documented local client can post JSON`() {
            val request = post("/api/todos").contentType(MediaType.APPLICATION_JSON).content("""{"title":"local"}""")
            mvc.perform(request.header("Origin", "https://foreign.invalid")).andExpect(status().isForbidden)
            mvc
                .perform(post("/api/todos").contentType(MediaType.APPLICATION_JSON).content("""{"title":"local"}"""))
                .andExpect(status().isCreated)
        }
    }

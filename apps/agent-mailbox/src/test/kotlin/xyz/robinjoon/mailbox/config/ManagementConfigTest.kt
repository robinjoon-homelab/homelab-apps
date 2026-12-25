package xyz.robinjoon.mailbox.config

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.SpringApplication
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.context.annotation.Import
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

class ManagementConfigTest {
    @Test
    fun `운영 지표는 관리 포트에서만 읽고 서비스 포트의 상태 확인과 접근 권한을 유지한다`() {
        EmbeddedPostgres.builder().setServerConfig("listen_addresses", "localhost").start().use { db ->
            SpringApplication
                .run(
                    ProbeApplication::class.java,
                    "--spring.main.cloud-platform=kubernetes",
                    "--MAILBOX_DOT_KEY=${UUID.randomUUID()}",
                    "--MAILBOX_MUSE_KEY=${UUID.randomUUID()}",
                    "--MAILBOX_PICKLE_KEY=${UUID.randomUUID()}",
                    "--MAILBOX_RELAY_KEY=${UUID.randomUUID()}",
                    "--server.port=0",
                    "--management.server.port=0",
                    "--server.address=127.0.0.1",
                    "--management.server.address=127.0.0.1",
                    "--spring.datasource.url=${db.getJdbcUrl("postgres", "postgres")}",
                    "--spring.datasource.username=postgres",
                    "--spring.datasource.password=",
                ).use { context ->
                    val service = context.environment.getRequiredProperty("local.server.port")
                    val management = context.environment.getRequiredProperty("local.management.port")
                    HttpClient.newHttpClient().use { client ->
                        assertThat(client.get(service, "/actuator/health").statusCode()).isEqualTo(200)
                        assertThat(client.get(service, "/actuator/prometheus").statusCode()).isEqualTo(401)
                        assertThat(client.get(service, "/v1/inbox").statusCode()).isEqualTo(401)
                        assertThat(client.get(management, "/actuator/metrics").statusCode()).isEqualTo(404)
                        assertThat(client.get(management, "/actuator/health").statusCode()).isEqualTo(404)
                        val post =
                            HttpRequest
                                .newBuilder(URI("http://127.0.0.1:$management/actuator/prometheus"))
                                .POST(HttpRequest.BodyPublishers.noBody())
                                .build()
                        assertThat(client.send(post, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(404)
                        client.get(service, "/private-probe-id?query=private-probe-value")
                        val metrics = client.get(management, "/actuator/prometheus")
                        assertThat(metrics.statusCode()).isEqualTo(200)
                        assertThat(metrics.body()).doesNotContain("private-probe-id", "private-probe-value")
                        assertThat(metrics.body()).contains("jvm_memory_used_bytes", "jvm_gc_", "hikaricp_connections_active")
                    }
                }
        }
    }

    private fun HttpClient.get(
        port: String,
        path: String,
    ): HttpResponse<String> = send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).build(), HttpResponse.BodyHandlers.ofString())

    @EnableAutoConfiguration
    @Import(ManagementConfig::class, MailboxAuthConfig::class)
    class ProbeApplication
}

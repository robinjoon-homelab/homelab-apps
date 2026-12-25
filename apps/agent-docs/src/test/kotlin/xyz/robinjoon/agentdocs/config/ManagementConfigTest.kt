package xyz.robinjoon.agentdocs.config

import io.mockk.every
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.SpringApplication
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.context.annotation.Import
import xyz.robinjoon.agentdocs.access.application.AccessFixtures
import xyz.robinjoon.agentdocs.access.application.port.input.CallerUseCase
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

class ManagementConfigTest {
    @Test
    fun `운영 지표는 관리 포트에서만 읽고 서비스 포트의 상태 확인과 접근 권한을 유지한다`() {
        SpringApplication
            .run(
                ProbeApplication::class.java,
                "--spring.profiles.active=prod",
                "--server.port=0",
                "--management.server.port=0",
                "--server.address=127.0.0.1",
                "--management.server.address=127.0.0.1",
                "--spring.datasource.url=jdbc:h2:mem:management",
                "--spring.datasource.driver-class-name=org.h2.Driver",
                "--spring.datasource.username=sa",
                "--spring.datasource.password=",
            ).use { context ->
                val service = context.environment.getRequiredProperty("local.server.port")
                val management = context.environment.getRequiredProperty("local.management.port")
                val callers = context.getBean(CallerUseCase::class.java)
                every { callers.callerFor("owner") } returns AccessFixtures.owner
                every { callers.callerFor("agent") } returns AccessFixtures.agentCaller
                HttpClient.newHttpClient().use { client ->
                    assertThat(
                        client.get(service, "/actuator").body(),
                    ).contains("health", "info", "metrics").doesNotContain("prometheus")
                    for (path in listOf("health", "health/liveness", "health/readiness", "info")) {
                        assertThat(client.get(service, "/actuator/$path").statusCode()).isEqualTo(200)
                    }
                    assertThat(client.get(service, "/actuator/metrics").statusCode()).isEqualTo(401)
                    assertThat(client.get(service, "/actuator/metrics", "owner").statusCode()).isEqualTo(200)
                    assertThat(client.get(service, "/actuator/metrics", "agent").statusCode()).isEqualTo(403)
                    assertThat(client.get(service, "/actuator/prometheus").statusCode()).isEqualTo(404)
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

    private fun HttpClient.get(
        port: String,
        path: String,
        token: String? = null,
    ): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path"))
        if (token != null) request.header("Authorization", "Bearer $token")
        return send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    @EnableAutoConfiguration
    @Import(ManagementConfig::class, AppLoginSecurityTest.Web::class)
    class ProbeApplication
}

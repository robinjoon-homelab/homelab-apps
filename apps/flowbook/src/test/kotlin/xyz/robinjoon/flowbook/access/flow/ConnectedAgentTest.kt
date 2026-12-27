package xyz.robinjoon.flowbook.access.flow

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.test.context.DynamicPropertyRegistrar
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.support.PostgresConfig
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/** 에이전트가 등록부터 회수까지 진짜 토큰으로 도구를 쓴다. GitHub만 가짜다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresConfig::class, ConnectedAgentTest.GitHubConfig::class)
class ConnectedAgentTest
    @Autowired
    constructor(
        @param:LocalServerPort private val port: Int,
    ) {
        @TestConfiguration(proxyBeanMethods = false)
        class GitHubConfig {
            @Bean
            fun github(): FakeGitHub = FakeGitHub()

            @Bean
            fun githubAddresses(github: FakeGitHub): DynamicPropertyRegistrar =
                DynamicPropertyRegistrar { registry ->
                    registry.add("spring.security.oauth2.client.provider.github.token-uri") { github.url("/token") }
                    registry.add("spring.security.oauth2.client.provider.github.user-info-uri") { github.url("/user") }
                }
        }

        private val json = JsonMapper.shared()
        private val http = HttpClient.newHttpClient()
        private val owner = Browser(port).apply { signIn("robinjoon") }

        @Test
        fun `등록하고 승인받은 토큰으로 도구를 쓰고 회수하면 바로 막힌다`() {
            val token = connect("permission" to "edit", "range" to "all")

            val created = tool(token, "manage", "action" to "create_space", "name" to "메모", "slug" to "notes")
            val listed = tool(token, "find", "space" to "notes")

            assertThat(listed.path("spaces").path(0).path("id")).isEqualTo(created.path("id"))
            val connection =
                owner
                    .get("/api/connections")
                    .json()
                    .path(0)
                    .path("id")
                    .stringValue()
            val csrf = "X-XSRF-TOKEN" to requireNotNull(owner.cookie("XSRF-TOKEN"))
            assertThat(owner.delete("/api/connections/$connection", csrf).statusCode()).isEqualTo(204)
            assertThat(post(token, "find").statusCode()).isEqualTo(401)
        }

        @Test
        fun `고른 스페이스만 맡긴 연결은 다른 스페이스를 볼 수도 만들 수도 없다`() {
            val everywhere = connect("permission" to "edit", "range" to "all")
            val (mine, other) =
                listOf("mine", "other").map {
                    tool(everywhere, "manage", "action" to "create_space", "name" to "$it 스페이스", "slug" to it).path("id").asString()
                }

            val limited = connect("permission" to "edit", "range" to "selected", "space" to mine)

            assertThat(
                tool(limited, "find").path("spaces").values().map { it.path("slug").asString() },
            ).containsExactly("mine")
            for (hidden in listOf(other, "other")) {
                assertThat(tool(limited, "read", "space" to hidden, "ask" to listOf(mapOf("q" to "status"))))
                    .isEqualTo(json.readTree("""{"error":"not_found","at":"space"}"""))
            }
            assertThat(tool(limited, "manage", "action" to "create_space", "name" to "x", "slug" to "x").path("error").asString())
                .isEqualTo("forbidden")
        }

        // 등록, 인가, 승인, 토큰 교환을 모두 거친다.
        private fun connect(vararg choice: Pair<String, String>): String {
            val registration = """{"client_name":"Codex","redirect_uris":["http://127.0.0.1:1455/cb"]}"""
            val agent = McpClient(port, Browser(port).json("/oauth/register", registration).text("client_id"), "http://127.0.0.1:1455/cb")
            val approval = owner.get(agent.authorizeUrl()).location()
            val approved =
                owner.submit(
                    "/oauth/authorize",
                    "_csrf" to owner.get(approval).csrf(),
                    "request" to approval.substringAfter("request="),
                    "decision" to "approve",
                    *choice,
                )
            assertThat(approved.statusCode()).isEqualTo(303)
            return agent.exchange(requireNotNull(parameter(approved.location(), "code"))).text("access_token")
        }

        private fun tool(
            token: String,
            name: String,
            vararg arguments: Pair<String, Any?>,
        ): JsonNode {
            val response = post(token, name, *arguments)
            assertThat(response.statusCode()).isEqualTo(200)
            return json.readTree(
                response
                    .json()
                    .path("result")
                    .path("content")
                    .path(0)
                    .path("text")
                    .asString(),
            )
        }

        private fun post(
            token: String,
            name: String,
            vararg arguments: Pair<String, Any?>,
        ): HttpResponse<String> {
            val params = mapOf("name" to name, "arguments" to mapOf(*arguments))
            val body = json.writeValueAsString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call", "params" to params))
            val request =
                HttpRequest
                    .newBuilder(URI("http://localhost:$port/mcp"))
                    .header("Authorization", "Bearer $token")
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build()
            return http.send(request, HttpResponse.BodyHandlers.ofString())
        }
    }

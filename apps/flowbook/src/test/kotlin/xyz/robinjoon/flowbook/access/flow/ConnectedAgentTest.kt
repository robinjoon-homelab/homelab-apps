package xyz.robinjoon.flowbook.access.flow

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.support.Pictures
import xyz.robinjoon.flowbook.support.PostgresConfig
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import javax.sql.DataSource

/** 에이전트가 등록부터 회수까지 진짜 토큰으로 도구를 쓴다. GitHub만 가짜다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresConfig::class, GitHubConfig::class)
class ConnectedAgentTest
    @Autowired
    constructor(
        @param:LocalServerPort private val port: Int,
        private val dataSource: DataSource,
    ) {
        private val json = JsonMapper.shared()
        private val http = HttpClient.newHttpClient()
        private val owner = Browser(port).signedIn()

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
            val csrf = "X-CSRF-TOKEN" to owner.get("/api/me").text("csrfToken")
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

        @Test
        fun `회수하거나 기간이 끝난 연결이 받아 둔 업로드 허가도 함께 끝난다`() {
            val everywhere = connect("permission" to "edit", "range" to "all")
            tool(everywhere, "manage", "action" to "create_space", "name" to "그림", "slug" to "pictures")
            val connections = json.readTree(owner.get("/api/connections").body()).values().map { it.path("id").asString() }
            val (kept, revoked, expired) = List(3) { connect("permission" to "edit", "range" to "all") }
            val secrets = listOf(kept, revoked, expired).map(::uploadSecret)
            val (expiredId, revokedId) =
                json
                    .readTree(
                        owner.get("/api/connections").body(),
                    ).values()
                    .map { it.path("id").asString() }
                    .filterNot { it in connections }

            check(owner.delete("/api/connections/$revokedId", "X-CSRF-TOKEN" to owner.get("/api/me").text("csrfToken")).statusCode() == 204)
            dataSource.connection.use {
                it.createStatement().execute("UPDATE connections SET expires_at = now() - interval '1 second' WHERE id = '$expiredId'")
            }

            assertThat(secrets.map(::upload)).containsExactly(200, 403, 403)
        }

        private fun uploadSecret(token: String): String =
            tool(token, "upload", "space" to "pictures", "description" to "그림")
                .path("run")
                .asString()
                .substringAfter("X-Upload-Token: ")
                .substringBefore("'")

        private fun upload(secret: String): Int {
            val request =
                HttpRequest
                    .newBuilder(URI("http://localhost:$port/api/uploads"))
                    .header("X-Upload-Token", secret)
                    .header("Content-Type", "application/octet-stream")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(Pictures.noise(4)))
                    .build()
            return http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()
        }

        // 등록, 인가, 승인, 토큰 교환을 모두 거친다.
        private fun connect(vararg choice: Pair<String, String>): String {
            val registration = """{"client_name":"Codex","redirect_uris":["http://127.0.0.1:1455/cb"]}"""
            val agent = McpClient(port, Browser(port).json("/oauth/register", registration).text("client_id"), "http://127.0.0.1:1455/cb")
            return agent.exchange(codeIn(owner.approve(agent, *choice))).text("access_token")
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

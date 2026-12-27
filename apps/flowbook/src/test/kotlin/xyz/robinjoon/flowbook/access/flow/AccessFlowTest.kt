package xyz.robinjoon.flowbook.access.flow

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.test.context.DynamicPropertyRegistrar
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataDocument
import xyz.robinjoon.flowbook.access.application.port.output.ClientMetadataSource
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import xyz.robinjoon.flowbook.application.model.SpaceSummary
import xyz.robinjoon.flowbook.application.port.output.SpaceCatalog
import xyz.robinjoon.flowbook.support.MovableClock
import xyz.robinjoon.flowbook.support.PostgresConfig
import java.net.http.HttpResponse
import java.security.Principal
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

/** 실제 서버에 브라우저와 에이전트로 접속해 로그인부터 회수까지 확인한다. GitHub과 스페이스 목록, MCP 처리기만 가짜다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresConfig::class, AccessFlowTest.OutsideConfig::class, AccessFlowTest.CallerController::class)
@ExtendWith(OutputCaptureExtension::class)
class AccessFlowTest
    @Autowired
    constructor(
        @param:LocalServerPort private val port: Int,
        private val clock: MovableClock,
        private val dataSource: DataSource,
    ) {
        @TestConfiguration(proxyBeanMethods = false)
        class OutsideConfig {
            @Bean
            fun github(): FakeGitHub = FakeGitHub()

            @Bean
            fun githubAddresses(github: FakeGitHub): DynamicPropertyRegistrar =
                DynamicPropertyRegistrar { registry ->
                    registry.add("spring.security.oauth2.client.provider.github.token-uri") { github.url("/token") }
                    registry.add("spring.security.oauth2.client.provider.github.user-info-uri") { github.url("/user") }
                }

            @Bean
            @Primary
            fun movableClock(): MovableClock = MovableClock(Instant.parse("2026-12-27T00:00:00Z"))

            @Bean
            @Primary
            fun twoSpaces(): SpaceCatalog =
                object : SpaceCatalog {
                    override fun list(): List<SpaceSummary> = listOf(SpaceSummary(notes, "메모 <앱>"), SpaceSummary(shop, "쇼핑"))
                }

            @Bean
            @Primary
            fun claudeCodeDocument(): ClientMetadataSource =
                object : ClientMetadataSource {
                    override fun fetch(clientId: String): ClientMetadataDocument =
                        ClientMetadataDocument(clientId, "Claude Code", listOf("http://localhost/callback"), "none")
                }
        }

        /** 저장 갈래가 만들 MCP 처리기를 대신해 요청에 실린 요청자를 그대로 돌려준다. */
        @RestController
        class CallerController {
            @GetMapping("/mcp/caller")
            fun caller(principal: Principal): Caller = (principal as CallerPrincipal).caller
        }

        private val claudeCode = McpClient(port, CLAUDE_CODE, "http://localhost:50111/callback")

        @Test
        fun `소유자는 GitHub으로 들어오고 로그아웃하면 복사한 쿠키도 통하지 않는다`() {
            val browser = Browser(port)

            assertThat(browser.get("/api/me").statusCode()).isEqualTo(401)
            assertThat(browser.signIn("RobinJoon").location()).isEqualTo("/login")
            assertThat(browser.get("/api/me").text("login")).isEqualTo("RobinJoon")

            val copied = requireNotNull(browser.cookie("web_session"))
            val other = Browser(port).apply { paste("web_session", copied) }
            assertThat(other.get("/api/me").statusCode()).isEqualTo(200)
            assertThat(browser.submit("/logout", "_csrf" to browser.get("/login").csrf()).location()).isEqualTo("/login")
            assertThat(browser.get("/api/me").statusCode()).isEqualTo(401)
            assertThat(other.get("/api/me").statusCode()).isEqualTo(401)
        }

        @Test
        fun `소유자가 아닌 GitHub 계정은 들어오지 못한다`() {
            val browser = Browser(port)

            assertThat(browser.signIn("stranger").location()).isEqualTo("/login?error=not_allowed")
            assertThat(browser.cookie("web_session")).isNull()
            assertThat(browser.get("/login?error=not_allowed").body()).contains("이 GitHub 계정으로는 들어올 수 없습니다.")
            assertThat(browser.get("/api/me").statusCode()).isEqualTo(401)
        }

        @Test
        fun `30일 동안 쓰지 않은 로그인은 끝나고 그 안에 쓰면 이어진다`() {
            val browser = owner()

            clock.advance(Duration.ofDays(29))
            assertThat(browser.get("/api/me").statusCode()).isEqualTo(200)
            clock.advance(Duration.ofDays(29))
            assertThat(browser.get("/api/me").statusCode()).isEqualTo(200)
            clock.advance(Duration.ofDays(30))
            assertThat(browser.get("/api/me").statusCode()).isEqualTo(401)
        }

        @Test
        fun `로그인하지 않고 승인 화면을 열면 로그인한 뒤 같은 화면으로 돌아온다`() {
            val browser = Browser(port)
            val approval = browser.get(claudeCode.authorizeUrl()).location()

            assertThat(browser.get(approval).location()).isEqualTo("/login")
            assertThat(browser.signIn(OWNER).location()).isEqualTo(approval)
            val page = browser.get(approval)
            assertThat(page.statusCode()).isEqualTo(200)
            assertThat(page.headers().firstValue("X-Frame-Options")).hasValue("DENY")
            assertThat(page.body())
                .contains("Claude Code", "claude.ai", "http://localhost:50111/callback", "메모 &lt;앱&gt;", notes.toString())
                .contains("value=\"comment\" checked")
                .doesNotContain("메모 <앱>")
        }

        @Test
        fun `고른 권한과 스페이스만 에이전트 요청자에 실린다`() {
            val approved = approve(owner(), claudeCode, "permission" to "comment", "range" to "selected", "space" to "$shop")

            assertThat(approved).startsWith("http://localhost:50111/callback?")
            assertThat(parameter(approved, "state")).isEqualTo("a b&c")
            assertThat(parameter(approved, "iss")).isEqualTo("http://localhost:8080")
            val tokens = claudeCode.exchange(codeIn(approved))
            assertThat(tokens.headers().firstValue("Cache-Control")).hasValue("no-store")
            assertThat(tokens.text("scope")).isEqualTo("comment")
            assertThat(tokens.json().path("expires_in").intValue()).isEqualTo(3600)

            val caller = claudeCode.callMcp(tokens.text("access_token")).json()
            assertThat(caller.path("kind").stringValue()).isEqualTo("AGENT")
            assertThat(caller.path("login").stringValue()).isEqualTo(OWNER)
            assertThat(caller.path("permission").stringValue()).isEqualTo("COMMENT")
            assertThat(caller.path("spaces").values().map { it.stringValue() }).containsExactly("$shop")
            assertThat(caller.path("client").stringValue()).isEqualTo("Claude Code (claude.ai)")
            assertThat(caller.path("connection").stringValue()).isIn(connectionIds(owner()))
        }

        @Test
        fun `등록한 클라이언트에 모든 스페이스를 맡기면 범위 없이 실린다`() {
            val registered =
                Browser(port).json("/oauth/register", """{"client_name":"Codex","redirect_uris":["http://127.0.0.1:1455/cb"]}""")
            val codex = McpClient(port, registered.text("client_id"), "http://127.0.0.1:1456/cb")

            val tokens = codex.exchange(codeIn(approve(owner(), codex, "permission" to "edit", "range" to "all")))

            val caller = codex.callMcp(tokens.text("access_token")).json()
            assertThat(caller.path("permission").stringValue()).isEqualTo("EDIT")
            assertThat(caller.path("spaces").isNull).isTrue()
            assertThat(caller.path("client").stringValue()).isEqualTo("Codex")
        }

        @Test
        fun `거절하면 클라이언트에 알리고 같은 요청을 다시 승인할 수 없다`() {
            val browser = owner()
            val approval = browser.get(claudeCode.authorizeUrl()).location()

            val denied = decide(browser, approval, "decision" to "deny")

            assertThat(denied.statusCode()).isEqualTo(303)
            assertThat(parameter(denied.location(), "error")).isEqualTo("access_denied")
            assertThat(parameter(denied.location(), "code")).isNull()
            assertThat(browser.get(approval).statusCode()).isEqualTo(404)
        }

        @Test
        fun `범위를 고르지 않거나 섞어 보내면 승인하지 않고 요청을 남겨 둔다`() {
            val browser = owner()
            val approval = browser.get(claudeCode.authorizeUrl()).location()
            val invalid =
                listOf(
                    arrayOf("permission" to "read"),
                    arrayOf("range" to "all"),
                    arrayOf("permission" to "read", "range" to "selected"),
                    arrayOf("permission" to "read", "range" to "all", "space" to "$notes"),
                    arrayOf("permission" to "read", "range" to "selected", "space" to "${UUID.randomUUID()}"),
                )

            for (choice in invalid) {
                assertThat(decide(browser, approval, "decision" to "approve", *choice).statusCode()).isEqualTo(400)
            }
            assertThat(browser.get(approval).statusCode()).isEqualTo(200)
        }

        @Test
        fun `다른 사이트가 보낸 승인은 거절하고 요청을 남겨 둔다`() {
            val browser = owner()
            val approval = browser.get(claudeCode.authorizeUrl()).location()
            val form =
                arrayOf("request" to approval.substringAfter("request="), "decision" to "approve", "permission" to "edit", "range" to "all")

            assertThat(browser.submit("/oauth/authorize", *form).statusCode()).isEqualTo(403)
            val foreign = owner().get("/login").csrf()
            assertThat(browser.submit("/oauth/authorize", *form, "_csrf" to foreign).statusCode()).isEqualTo(403)
            assertThat(browser.get(approval).statusCode()).isEqualTo(200)
        }

        @Test
        fun `등록하지 않은 주소로는 보내지 않고 다른 잘못은 클라이언트에 돌려보낸다`() {
            val browser = Browser(port)

            for (address in listOf("https://evil.example/callback", "http://localhost:50111/other")) {
                val refused = browser.get(claudeCode.authorizeUrl("redirect_uri" to address))
                assertThat(refused.statusCode()).isEqualTo(400)
                assertThat(refused.headers().firstValue("Location")).isEmpty()
            }
            val plain = browser.get(claudeCode.authorizeUrl("code_challenge_method" to "plain")).location()
            assertThat(parameter(plain, "error")).isEqualTo("invalid_request")
            val foreign = browser.get(claudeCode.authorizeUrl("resource" to "https://other.example/mcp")).location()
            assertThat(parameter(foreign, "error")).isEqualTo("invalid_target")
        }

        @Test
        fun `코드는 신청할 때와 같은 값으로 한 번만 바꿀 수 있다`() {
            val code = codeIn(approve(owner(), claudeCode, "permission" to "read", "range" to "all"))
            val mismatches =
                listOf(
                    "code_verifier" to "w".repeat(64),
                    "redirect_uri" to "http://localhost:50112/callback",
                    "client_id" to "https://other.example/client",
                )

            for (mismatch in mismatches) assertRefused(claudeCode.exchange(code, mismatch))
            assertThat(claudeCode.exchange(code).statusCode()).isEqualTo(200)
            assertRefused(claudeCode.exchange(code))
        }

        @Test
        fun `승인을 기다리는 요청과 승인한 코드는 10분 뒤 끝난다`() {
            val browser = owner()
            val approval = browser.get(claudeCode.authorizeUrl()).location()
            val code = codeIn(approve(browser, claudeCode, "permission" to "read", "range" to "all"))

            clock.advance(Duration.ofMinutes(10))

            assertThat(browser.get(approval).statusCode()).isEqualTo(404)
            assertRefused(claudeCode.exchange(code))
        }

        @Test
        fun `갱신하면 이전 토큰은 모두 끝나고 새 토큰은 계속 통한다`() {
            val first = connect()
            clock.advance(Duration.ofMinutes(1))

            val second = claudeCode.refresh(first.text("refresh_token"))

            assertThat(second.text("scope")).isEqualTo("read")
            assertThat(claudeCode.callMcp(first.text("access_token")).statusCode()).isEqualTo(401)
            assertRefused(claudeCode.refresh(first.text("refresh_token")))
            assertThat(claudeCode.callMcp(second.text("access_token")).statusCode()).isEqualTo(200)
        }

        @Test
        fun `접근 토큰은 한 시간, 연결은 90일 뒤 끝난다`() {
            val tokens = connect()

            clock.advance(Duration.ofHours(1))
            assertThat(claudeCode.callMcp(tokens.text("access_token")).statusCode()).isEqualTo(401)
            val refreshed = claudeCode.refresh(tokens.text("refresh_token"))
            assertThat(refreshed.statusCode()).isEqualTo(200)

            clock.advance(Duration.ofDays(90))
            assertRefused(claudeCode.refresh(refreshed.text("refresh_token")))
        }

        @Test
        fun `소유자가 회수한 연결만 끝난다`() {
            val kept = connect()
            val before = connectionIds(owner())
            val tokens = connect()
            val browser = owner()
            val id = (connectionIds(browser) - before.toSet()).single()

            assertThat(browser.delete("/api/connections/$id").statusCode()).isEqualTo(403)
            val token = "X-XSRF-TOKEN" to requireNotNull(browser.cookie("XSRF-TOKEN"))
            assertThat(browser.delete("/api/connections/$id", token).statusCode()).isEqualTo(204)

            assertThat(claudeCode.callMcp(tokens.text("access_token")).statusCode()).isEqualTo(401)
            assertRefused(claudeCode.refresh(tokens.text("refresh_token")))
            assertThat(claudeCode.callMcp(kept.text("access_token")).statusCode()).isEqualTo(200)
            assertThat(browser.delete("/api/connections/${UUID.randomUUID()}", token).statusCode()).isEqualTo(404)
        }

        @Test
        fun `클라이언트가 토큰을 돌려주면 연결이 끝난다`() {
            val tokens = connect()

            assertThat(claudeCode.revoke(tokens.text("refresh_token")).statusCode()).isEqualTo(200)

            assertThat(claudeCode.callMcp(tokens.text("access_token")).statusCode()).isEqualTo(401)
            assertThat(claudeCode.revoke(tokens.text("access_token")).statusCode()).isEqualTo(200)
            assertThat(claudeCode.revoke("access_unknown").statusCode()).isEqualTo(200)
        }

        @Test
        fun `에이전트 토큰과 사람의 쿠키는 서로의 경로에서 통하지 않는다`() {
            val token = "Authorization" to "Bearer ${connect().text("access_token")}"
            val browser = owner()

            assertThat(Browser(port).get("/api/connections", token).statusCode()).isEqualTo(401)
            assertThat(Browser(port).get("/api/me", token).statusCode()).isEqualTo(401)
            val refused = browser.get("/mcp/caller")
            assertThat(refused.statusCode()).isEqualTo(401)
            assertThat(refused.headers().firstValue("WWW-Authenticate"))
                .hasValue(
                    "Bearer resource_metadata=\"http://localhost:8080/.well-known/oauth-protected-resource/mcp\", " +
                        "scope=\"read comment edit\"",
                )
            assertThat(browser.json("/mcp", "{}").statusCode()).isEqualTo(401)
        }

        @Test
        fun `형식이 틀린 토큰 요청은 로그인하라는 응답으로 바뀌지 않는다`() {
            assertThat(Browser(port).json("/oauth/token", "{}").statusCode()).isEqualTo(415)
            assertThat(Browser(port).json("/oauth/register", "{").statusCode()).isEqualTo(400)
        }

        @Test
        fun `토큰과 코드 원문은 데이터베이스와 로그에 남지 않는다`(output: CapturedOutput) {
            val browser = owner()
            val code = codeIn(approve(browser, claudeCode, "permission" to "read", "range" to "all"))
            val tokens = claudeCode.exchange(code)
            val refreshed = claudeCode.refresh(tokens.text("refresh_token"))
            claudeCode.exchange(code)
            claudeCode.refresh(tokens.text("refresh_token"))
            browser.get("/login/oauth2/code/github?error=access_denied&error_description=leaked-description&state=leaked-state")
            val secrets =
                listOf(code, requireNotNull(browser.cookie("web_session")), FakeGitHub.TOKEN_PREFIX, "test-secret", "leaked-") +
                    listOf(tokens, refreshed).flatMap { listOf(it.text("access_token"), it.text("refresh_token")) }

            assertThat(output.all).contains("GitHub sign-in failed")
            assertThat(output.all).doesNotContain(secrets)
            assertThat(storedRows()).isNotEmpty.allSatisfy { row -> assertThat(row).doesNotContain(secrets) }
        }

        private fun owner(): Browser = Browser(port).apply { signIn(OWNER) }

        private fun decide(
            browser: Browser,
            approval: String,
            vararg choice: Pair<String, String>,
        ): HttpResponse<String> =
            browser.submit(
                "/oauth/authorize",
                "_csrf" to browser.get(approval).csrf(),
                "request" to approval.substringAfter("request="),
                *choice,
            )

        private fun approve(
            browser: Browser,
            client: McpClient,
            vararg choice: Pair<String, String>,
        ): String {
            val approval = browser.get(client.authorizeUrl()).location()
            val approved = decide(browser, approval, "decision" to "approve", *choice)
            assertThat(approved.statusCode()).isEqualTo(303)
            return approved.location()
        }

        private fun connect(): HttpResponse<String> =
            claudeCode.exchange(codeIn(approve(owner(), claudeCode, "permission" to "read", "range" to "all")))

        private fun codeIn(location: String): String = requireNotNull(parameter(location, "code"))

        private fun connectionIds(browser: Browser): List<String> =
            browser
                .get("/api/connections")
                .json()
                .values()
                .map { it.path("id").stringValue() }

        private fun assertRefused(response: HttpResponse<String>) {
            assertThat(response.statusCode()).isEqualTo(400)
            assertThat(response.text("error")).isEqualTo("invalid_grant")
        }

        private fun storedRows(): List<String> =
            dataSource.connection.use { connection ->
                listOf("web_sessions", "oauth_clients", "authorization_requests", "connections").flatMap { table ->
                    val rows = connection.createStatement().executeQuery("SELECT t::text FROM $table t")
                    generateSequence { if (rows.next()) rows.getString(1) else null }.toList()
                }
            }

        private companion object {
            const val OWNER = "robinjoon"
            const val CLAUDE_CODE = "https://claude.ai/oauth/claude-code-client-metadata"
            val notes: UUID = UUID.fromString("33333333-3333-4333-8333-333333333333")
            val shop: UUID = UUID.fromString("44444444-4444-4444-8444-444444444444")
        }
    }

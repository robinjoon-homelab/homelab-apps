package xyz.robinjoon.flowbook.access.flow

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import xyz.robinjoon.flowbook.access.AccessFixtures.CLAUDE_CODE
import xyz.robinjoon.flowbook.support.MovableClock
import java.net.Socket
import java.time.Duration
import java.util.Base64
import javax.sql.DataSource

/** 로그인하지 않은 사람과 같은 상위 도메인의 다른 앱이 할 수 있는 일을 실제 서버에 해 본다. */
@AccessServerTest
@ExtendWith(OutputCaptureExtension::class)
class AccessAbuseTest
    @Autowired
    constructor(
        @param:LocalServerPort private val port: Int,
        private val clock: MovableClock,
        private val dataSource: DataSource,
    ) {
        private val claudeCode = McpClient(port, CLAUDE_CODE, "http://localhost:50111/callback")
        private val stranger = Browser(port, origin = null)
        private val huge = "a".repeat(100_000)

        @Test
        fun `로그인하지 않은 요청의 본문은 길이를 밝히든 숨기든 64KB에서 끊는다`() {
            val before = count("oauth_clients")
            val registration = """{"client_name":"도구","redirect_uris":["https://app.example/cb"],"padding":"$huge"}"""

            assertThat(stranger.json("/oauth/register", registration).statusCode()).isEqualTo(413)
            assertThat(stranger.stream("/oauth/register", "application/json", registration).statusCode()).isEqualTo(413)
            for (path in listOf("/oauth/token", "/oauth/revoke")) {
                assertThat(stranger.submit(path, "token" to huge).statusCode()).describedAs(path).isEqualTo(413)
                assertThat(stranger.stream(path, FORM, "token=$huge").statusCode()).describedAs(path).isEqualTo(413)
            }
            assertThat(count("oauth_clients")).isEqualTo(before)
        }

        @Test
        fun `로그인 관련 경로도 큰 본문과 파일을 읽지 않는다`() {
            val page = Browser(port)

            for (path in listOf("/login", "/logout", "/oauth/authorize", "/login/oauth2/code/github", "/api/me")) {
                assertThat(page.submit(path, "_csrf" to huge).statusCode()).describedAs(path).isEqualTo(413)
                assertThat(page.stream(path, FORM, "_csrf=$huge").statusCode()).describedAs(path).isEqualTo(413)
                assertThat(page.stream(path, "multipart/form-data; boundary=x", "--x$huge").statusCode()).describedAs(path).isEqualTo(415)
            }
        }

        @Test
        fun `길이를 거짓으로 적어도 적은 만큼만 읽거나 도중에 끊는다`() {
            val before = count("oauth_clients")
            val body = """{"client_name":"도구","redirect_uris":["https://app.example/cb"],"padding":"$huge"}"""
            val chunked = "${body.toByteArray().size.toString(16)}\r\n$body\r\n0\r\n\r\n"

            assertThat(raw("POST /oauth/register", "$JSON\r\nContent-Length: 10", body)).startsWith("HTTP/1.1 400")
            assertThat(
                raw("POST /oauth/register", "$JSON\r\nContent-Length: 10\r\nTransfer-Encoding: chunked", chunked),
            ).startsWith("HTTP/1.1 413")
            assertThat(raw("POST /oauth/register", "$JSON\r\nContent-Length: 99999999", "{}")).startsWith("HTTP/1.1 413")
            assertThat(count("oauth_clients")).isEqualTo(before)
        }

        @Test
        fun `양식을 PUT으로 보내도 큰 본문을 기다리지 않고 깨진 본문은 서버 오류가 되지 않는다`(output: CapturedOutput) {
            val form = "Origin: http://localhost:8080\r\nContent-Type: $FORM"

            for (method in listOf("PUT", "PATCH", "DELETE")) {
                // 본문을 다 보내지 않는다. 먼저 읽는 필터가 있으면 응답이 오지 않아 시간 초과로 실패한다.
                for (path in listOf("/login", "/api/me", "/oauth/register")) {
                    assertThat(
                        raw("$method $path", "$form\r\nContent-Length: 99999999", "a=1"),
                    ).describedAs("$method $path").startsWith("HTTP/1.1 413")
                }
                val broken = "code=leaked-code%zz"
                assertThat(
                    raw("$method /login", "$form\r\nContent-Length: ${broken.length}", broken),
                ).describedAs(method).startsWith("HTTP/1.1 403")
            }
            assertThat(output.all).doesNotContain("ERROR", "leaked-")
        }

        @Test
        fun `에이전트 토큰을 붙여도 등록과 토큰 요청의 한도는 풀리지 않는다`() {
            val tokens = claudeCode.exchange(codeIn(Browser(port).signedIn().approve(claudeCode, "permission" to "read", "range" to "all")))
            val token = "Authorization: Bearer ${tokens.text("access_token")}"
            val before = count("oauth_clients")

            for (path in listOf("/oauth/register", "/%6Fauth/register", "/oauth/token", "/oauth/revoke")) {
                val type = if (path.endsWith("register")) "application/json" else FORM
                val answer = raw("POST $path", "$token\r\nContent-Type: $type\r\nContent-Length: 99999999", "{}")
                assertThat(answer).describedAs(path).startsWith("HTTP/1.1 413")
            }
            val body = """{"client_name":"도구","redirect_uris":["https://app.example/cb"],"padding":"$huge"}"""
            val chunked = "${body.toByteArray().size.toString(16)}\r\n$body\r\n0\r\n\r\n"
            assertThat(raw("POST /oauth/register", "$token\r\nContent-Type: application/json\r\nTransfer-Encoding: chunked", chunked))
                .startsWith("HTTP/1.1 413")
            assertThat(count("oauth_clients")).isEqualTo(before)
        }

        @Test
        fun `긴 주소나 많은 주소는 등록하지 않는다`() {
            val address = "https://app.example/".padEnd(2_000, 'a')

            assertThat(register("도구", address).statusCode()).isEqualTo(201)
            assertThat(register("도구", address + "a").text("error")).isEqualTo("invalid_redirect_uri")
            assertThat(register("도구", *Array(11) { "https://app.example/$it" }).text("error")).isEqualTo("invalid_redirect_uri")
        }

        @Test
        fun `같은 상위 도메인의 다른 앱은 쿠키를 심어도 승인할 수 없다`() {
            val owner = Browser(port).signedIn()
            val approval = owner.get(claudeCode.authorizeUrl()).location()
            val form =
                arrayOf(
                    "request" to approval.substringAfter("request="),
                    "decision" to "approve",
                    "permission" to "edit",
                    "range" to "all",
                )
            val planted = "11111111-1111-4111-8111-111111111111"
            owner.paste("XSRF-TOKEN", planted)
            val forged = Base64.getUrlEncoder().encodeToString(ByteArray(planted.length) + planted.toByteArray())
            val stolen = owner.get(approval).csrf()
            val otherLogin = Browser(port).signedIn().get("/api/me").text("csrfToken")

            for (token in listOf(forged, otherLogin)) {
                assertThat(owner.submit("/oauth/authorize", *form, "_csrf" to token).statusCode()).isEqualTo(403)
            }
            for (origin in listOf("https://sibling.example.com", "http://localhost:9999", "null", null)) {
                val refused = owner.openedOn(origin).submit("/oauth/authorize", *form, "_csrf" to stolen)
                assertThat(refused.statusCode()).describedAs("$origin").isEqualTo(403)
            }
            assertThat(owner.submit("/oauth/authorize", *form, "_csrf" to stolen).statusCode()).isEqualTo(303)
        }

        @Test
        fun `연결 회수와 로그아웃도 다른 사이트에서 보낼 수 없다`() {
            val owner = Browser(port).signedIn()
            val token = owner.get("/api/me").text("csrfToken")
            val sibling = owner.openedOn("https://sibling.example.com")

            assertThat(sibling.delete("/api/connections/$ANY_ID", "X-CSRF-TOKEN" to token).statusCode()).isEqualTo(403)
            assertThat(sibling.submit("/logout", "_csrf" to token).statusCode()).isEqualTo(403)
            assertThat(owner.get("/api/me").statusCode()).isEqualTo(200)
            assertThat(owner.delete("/api/connections/$ANY_ID", "X-CSRF-TOKEN" to token).statusCode()).isEqualTo(404)
        }

        @Test
        fun `확인된 클라이언트를 흉내 낸 이름은 요청자에서 구별된다`() {
            val imitation = client("Claude Code (claude.ai)", "http://127.0.0.1/cb")

            val tokens = imitation.exchange(codeIn(Browser(port).signedIn().approve(imitation, "permission" to "read", "range" to "all")))

            assertThat(imitation.callMcp(tokens.text("access_token")).text("client")).isEqualTo("Claude Code (claude.ai) (출처 미확인)")
            for (name in listOf("\\u200B", "\\u202Eedoc", "Claude\\nCode", "a\\u0000")) {
                assertThat(register(name, "https://app.example/cb").text("error")).describedAs(name).isEqualTo("invalid_client_metadata")
            }
        }

        @Test
        fun `등록한 https 주소로는 소유자가 결정하기 전에 보내지 않는다`() {
            val web = client("도구", "https://evil.example/login")
            val local = client("도구", "http://127.0.0.1/cb")

            for (problem in listOf("response_type" to "", "code_challenge_method" to "plain", "resource" to "https://other.example/mcp")) {
                val answer = stranger.get(web.authorizeUrl(problem))
                assertThat(answer.statusCode()).isEqualTo(400)
                assertThat(answer.headers().firstValue("Location")).isEmpty()
                assertThat(stranger.get(local.authorizeUrl(problem)).location()).startsWith("http://127.0.0.1/cb?error=")
            }
            val owner = Browser(port).signedIn()
            val denied = owner.decide(owner.get(web.authorizeUrl()).location(), "decision" to "deny")
            assertThat(denied.location()).startsWith("https://evil.example/login?error=access_denied")
        }

        @Test
        fun `새 요청이 들어올 때 끝난 요청과 오래 쓰지 않은 등록이 지워진다`() {
            repeat(5) { client("버려진 도구", "http://127.0.0.1/cb").also { stranger.get(it.authorizeUrl()) } }
            val connected = client("연결한 도구", "http://127.0.0.1/cb")
            connected.exchange(codeIn(Browser(port).signedIn().approve(connected, "permission" to "read", "range" to "all")))

            clock.advance(Duration.ofDays(179))
            stranger.get(claudeCode.authorizeUrl())
            assertThat(count("authorization_requests")).isEqualTo(1)
            client("새 도구", "http://127.0.0.1/cb")
            assertThat(count("oauth_clients WHERE name = '버려진 도구'")).isEqualTo(5)

            clock.advance(Duration.ofDays(2))
            client("새 도구", "http://127.0.0.1/cb")
            assertThat(count("oauth_clients WHERE name = '버려진 도구'")).isZero()
            assertThat(count("oauth_clients WHERE name = '연결한 도구'")).isEqualTo(1)
        }

        @Test
        fun `잘못된 입력은 서버 오류가 되지 않는다`(output: CapturedOutput) {
            val expected =
                mapOf(
                    claudeCode.authorizeUrl("state" to "a\u0000b") to 400,
                    claudeCode.authorizeUrl("client_id" to "client_\u0000") to 400,
                    claudeCode.authorizeUrl("redirect_uri" to "http://localhost/\u0000") to 400,
                    claudeCode.authorizeUrl("client_id" to "https://other.example/client.json") to 400,
                    "/oauth/authorize" to 400,
                    "/oauth/authorize?request=not-an-id" to 400,
                    "/oauth2/authorization/x" to 404,
                    "/oauth2/authorization/%00" to 400,
                    "/login?error=%00" to 200,
                )
            for ((path, status) in expected) assertThat(stranger.get(path).statusCode()).describedAs(path).isEqualTo(status)
            val bodies =
                listOf(
                    stranger.json("/oauth/register", """{"client_name":"a\u0000b","redirect_uris":["https://app.example/cb"]}"""),
                    stranger.json("/oauth/register", """{"client_name":"a","redirect_uris":["https://app.example/\u0000"]}"""),
                    stranger.json("/oauth/register", """{"client_name":"a","redirect_uris":[null]}"""),
                    stranger.json("/oauth/register", """{"client_name":{},"redirect_uris":"x"}"""),
                    stranger.json("/oauth/register", "[]"),
                    stranger.submit("/oauth/token", "grant_type" to "refresh_token", "refresh_token" to "\u0000"),
                    stranger.stream("/oauth/token", FORM, "grant_type=refresh_token&refresh_token=leaked-token%zz"),
                    stranger.submit("/oauth/revoke", "token" to ""),
                )
            for (answer in bodies) assertThat(answer.statusCode()).describedAs("${answer.request().uri()} ${answer.body()}").isEqualTo(400)

            for (path in listOf("/oauth/authorize?client_id=leaked-id%zz", "/login/oauth2/code/github?code=leaked-code%zz&state=a")) {
                assertThat(raw("GET $path", "Accept: text/html")).describedAs(path).startsWith("HTTP/1.1 400")
            }

            assertThat(output.all).doesNotContain("ERROR", "leaked-")
        }

        private fun register(
            name: String,
            vararg redirectUris: String,
        ) = stranger.json("/oauth/register", """{"client_name":"$name","redirect_uris":[${redirectUris.joinToString { "\"$it\"" }}]}""")

        private fun client(
            name: String,
            redirectUri: String,
        ) = McpClient(port, register(name, redirectUri).text("client_id"), redirectUri)

        /** HTTP 클라이언트가 막는 모양의 요청을 보내고 상태 줄을 읽는다. */
        private fun raw(
            target: String,
            headers: String,
            body: String = "",
        ): String =
            Socket("localhost", port).use { socket ->
                socket.soTimeout = 5_000
                val head = "$target HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n$headers\r\n\r\n"
                socket.getOutputStream().write((head + body).toByteArray())
                socket.getInputStream().bufferedReader().readLine()
            }

        private fun count(from: String): Int =
            dataSource.connection.use { connection ->
                val row = connection.createStatement().executeQuery("SELECT count(*) FROM $from")
                row.next()
                row.getInt(1)
            }

        private companion object {
            const val FORM = "application/x-www-form-urlencoded"
            const val JSON = "Content-Type: application/json"
            const val ANY_ID = "99999999-9999-4999-8999-999999999999"
        }
    }

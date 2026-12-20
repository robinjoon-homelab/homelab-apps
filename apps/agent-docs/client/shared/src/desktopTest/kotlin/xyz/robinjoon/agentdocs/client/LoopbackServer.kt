package xyz.robinjoon.agentdocs.client

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.TimeUnit

// GitHub 토큰과 프로필만 루프백으로 대체한다. 사용자 등록과 세션 발급은 실제 서버가 수행한다.
internal class LoopbackServer(private val jar: File, postgresCompatibility: Boolean = false) : AutoCloseable {
    // 편집 통계 저장소의 insertIgnore는 H2 기본 모드에서 지원되지 않는다.
    private val mode = if (postgresCompatibility) ";MODE=PostgreSQL" else ""
    private val github = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val provider = "http://127.0.0.1:${github.address.port}"
    private val browser = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()
    private val root = Files.createTempDirectory("agent-docs-contract").toFile()
    val clientDirectory = File(root, "client").absolutePath
    private val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
    val origin = "http://127.0.0.1:$port"
    private var process: Process? = null

    fun start() {
        githubFixture()
        val command = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/java").absolutePath, "-jar", jar.absolutePath,
            "--server.address=127.0.0.1", "--server.port=$port",
            "--agent-docs.owner=fixture", "--agent-docs.public-url=$origin",
            "--spring.datasource.url=jdbc:h2:mem:app_contract$mode;DB_CLOSE_DELAY=-1",
            "--spring.security.oauth2.client.provider.github.authorization-uri=$provider/authorize",
            "--spring.security.oauth2.client.provider.github.token-uri=$provider/token",
            "--spring.security.oauth2.client.provider.github.user-info-uri=$provider/user",
        )
        command.environment().clear()
        val log = File(root, "server.log")
        val server = command.directory(root).redirectErrorStream(true).redirectOutput(log).start()
        process = server
        repeat(300) {
            if (!server.isAlive) error("테스트 서버가 시작 전에 종료됐습니다.")
            if (log.readText().contains("Started ") && get("/actuator/health").statusCode() == 200) return
            Thread.sleep(100)
        }
        error("테스트 서버가 30초 안에 시작하지 않았습니다.")
    }

    private fun githubFixture() {
        github.createContext("/token") { exchange ->
            val code = query(exchange.requestBody.readBytes().decodeToString()).getValue("code")
            check(code == "fixture" || code == "uninvited")
            exchange.json("""{"access_token":"$code","token_type":"bearer","expires_in":120}""")
        }
        github.createContext("/user") { exchange ->
            val invited = exchange.requestHeaders.getFirst("Authorization") == "Bearer fixture"
            val profile = if (invited) """{"id":101,"login":"fixture"}""" else """{"id":102,"login":"uninvited"}"""
            exchange.json(profile)
        }
        github.start()
    }

    private fun HttpExchange.json(body: String) {
        responseHeaders.set("Content-Type", "application/json")
        sendResponseHeaders(200, body.encodeToByteArray().size.toLong())
        responseBody.use { it.write(body.encodeToByteArray()) }
    }

    private fun query(text: String): Map<String, String> = text.split('&').associate {
        it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8)
    }

    private fun get(path: String, cookie: String = ""): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI(origin + path)).timeout(Duration.ofSeconds(5))
        if (cookie.isNotEmpty()) request.header("Cookie", cookie)
        return browser.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun githubRedirect(path: String, outcome: String): HttpResponse<String> {
        val redirect = get(path)
        check(redirect.statusCode() == 302)
        val cookie = redirect.headers().allValues("Set-Cookie").single { it.startsWith("JSESSIONID=") }.substringBefore(';')
        val target = redirect.headers().firstValue("Location").orElseThrow()
        check(target.startsWith("$provider/authorize?"))
        val params = query(URI(target).rawQuery)
        check(params["redirect_uri"] == "$origin/login/oauth2/code/github")
        val state = URLEncoder.encode(params.getValue("state"), Charsets.UTF_8)
        val result = if (outcome == "cancel") "error=access_denied&error_description=private" else "code=$outcome"
        val response = get("/login/oauth2/code/github?state=$state&$result", cookie)
        check(response.statusCode() == 302)
        return response
    }

    fun webSession(): String {
        val response = githubRedirect("/oauth2/authorization/github?next=/workspace", "fixture")
        val location = response.headers().firstValue("Location").orElseThrow()
        check(location == "/workspace" || location == "$origin/workspace")
        return response.headers().allValues("Set-Cookie").single { it.startsWith("agent_docs_session=") }.substringBefore(';')
    }

    fun callback(login: BrowserLogin, outcome: String): String {
        check(login.authorizationUrl.startsWith("$origin/oauth2/authorization/github?"))
        val response = githubRedirect(login.authorizationUrl.removePrefix(origin), outcome)
        check(response.headers().allValues("Set-Cookie").none { it.startsWith("agent_docs_session=") })
        val callback = response.headers().firstValue("Location").orElseThrow()
        check(callback.startsWith(login.redirectUri + "?") && "private" !in callback)
        return callback
    }

    fun verifyLogout(session: String, web: String) {
        check(get("/api/me", web).statusCode() == 200) { "브라우저 세션이 종료됐습니다." }
        check(get("/api/me", session).statusCode() == 401) { "앱 세션이 종료되지 않았습니다." }
    }

    fun stop() {
        process?.let {
            it.destroy()
            if (!it.waitFor(5, TimeUnit.SECONDS)) it.destroyForcibly().waitFor()
        }
        process = null
    }

    override fun close() {
        stop()
        github.stop(0)
        root.deleteRecursively()
    }
}

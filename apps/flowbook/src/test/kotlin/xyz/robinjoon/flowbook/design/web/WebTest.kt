package xyz.robinjoon.flowbook.design.web

import org.springframework.context.annotation.Import
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.access.flow.Browser
import xyz.robinjoon.flowbook.access.flow.GitHubConfig
import xyz.robinjoon.flowbook.access.flow.signedIn
import xyz.robinjoon.flowbook.design.domain.flow.space
import xyz.robinjoon.flowbook.support.McpTest
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/** 에이전트가 MCP로 만든 것을 로그인한 사람이 웹에서 본다. GitHub과 에이전트의 승인 절차만 가짜다. */
@Import(GitHubConfig::class)
abstract class WebTest : McpTest() {
    protected val owner by lazy { Browser(port).signedIn() }

    private val http = HttpClient.newHttpClient()

    protected fun page(path: String): JsonNode {
        val response = owner.get(path)
        check(response.statusCode() == 200) { "${response.statusCode()}: ${response.body()}" }
        return json(response.body())
    }

    /** 화면이 보내는 것처럼 CSRF 토큰을 붙인다. */
    protected fun change(
        method: String,
        path: String,
        body: String = "",
    ): HttpResponse<String> = owner.call(method, path, body, "X-CSRF-TOKEN" to csrf)

    private val csrf by lazy { json(owner.get("/api/me").body()).path("csrfToken").asString() }

    /** `upload` 도구가 준 명령에서 비밀만 꺼낸다. */
    protected fun secret(space: String): String =
        agent
            .ok("upload", "space" to space, "description" to "시험 그림")
            .path("run")
            .asString()
            .substringAfter("X-Upload-Token: ")
            .substringBefore("'")

    protected fun send(
        body: HttpRequest.BodyPublisher,
        vararg headers: Pair<String, String>,
    ): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port/api/uploads")).POST(body)
        for ((name, value) in headers) request.header(name, value)
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    protected fun send(
        secret: String,
        bytes: ByteArray,
    ): HttpResponse<String> = send(HttpRequest.BodyPublishers.ofByteArray(bytes), "X-Upload-Token" to secret, binary)

    protected fun asset(
        space: String,
        bytes: ByteArray,
    ): String {
        val sent = send(secret(space), bytes)
        check(sent.statusCode() == 200) { sent.body() }
        return json(sent.body()).path("asset").asString()
    }

    protected companion object {
        val binary = "Content-Type" to "application/octet-stream"
    }
}

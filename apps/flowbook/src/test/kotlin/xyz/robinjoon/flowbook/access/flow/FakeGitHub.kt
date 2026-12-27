package xyz.robinjoon.flowbook.access.flow

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest

/** 로그인 코드에 적힌 이름을 로그인한 계정으로 알려 준다. */
class FakeGitHub : AutoCloseable {
    private val server =
        MockWebServer().apply {
            dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse =
                        if (request.path == "/token") token(request) else user(request)
                }
            start()
        }

    fun url(path: String): String = server.url(path).toString()

    // GitHub의 응답에는 8KB가 넘는 헤더가 온다. Apache HttpClient의 기본값으로는 읽지 못해 Agent Docs의 로그인이 끊긴 적이
    // 있으므로, 클래스 경로가 바뀌어도 읽을 수 있는지 함께 확인한다.
    private fun token(request: RecordedRequest): MockResponse {
        val login =
            request.body
                .readUtf8()
                .substringAfter("code=")
                .substringBefore('&')
        return json("""{"access_token":"$TOKEN_PREFIX$login","token_type":"bearer","scope":"read:user"}""")
            .setHeader("X-Long", "x".repeat(10_000))
    }

    private fun user(request: RecordedRequest): MockResponse {
        val login = request.getHeader("Authorization").orEmpty().substringAfter(TOKEN_PREFIX)
        return json("""{"id":42,"login":"$login"}""")
    }

    private fun json(body: String): MockResponse = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    override fun close() = server.close()

    companion object {
        const val TOKEN_PREFIX = "gho_"
    }
}

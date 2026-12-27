package xyz.robinjoon.flowbook.access.flow

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.TestPropertySource
import xyz.robinjoon.flowbook.access.AccessFixtures.OWNER
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers

/** TLS를 앞단에서 푸는 운영과 같은 조건이다. Secure 쿠키를 http로 보내는 브라우저는 없으므로 헤더를 직접 다룬다. */
@AccessServerTest
@TestPropertySource(properties = ["access.public-url=https://flow.example.com"])
class HttpsCookieTest
    @Autowired
    constructor(
        @param:LocalServerPort private val port: Int,
    ) {
        private val client = HttpClient.newHttpClient()

        @Test
        fun `https에서는 모든 쿠키를 다른 앱이 심을 수 없는 이름으로 만들고 그 이름만 읽는다`() {
            val start = get("/oauth2/authorization/github")
            val login = start.cookies().single()
            val state = start.location().substringAfter("state=").substringBefore('&')
            val finish = get("/login/oauth2/code/github?code=$OWNER&state=$state", login.substringBefore(';'))
            val session = finish.cookies().single { "web_session" in it }

            for (cookie in start.cookies() + finish.cookies()) {
                assertThat(cookie).startsWith("__Host-").contains("; Path=/", "; Secure", "; HttpOnly").doesNotContain("Domain")
            }
            val value = session.substringBefore(';')
            assertThat(get("/api/me", value).statusCode()).isEqualTo(200)
            assertThat(get("/api/me", value.removePrefix("__Host-")).statusCode()).isEqualTo(401)
        }

        private fun get(
            path: String,
            cookie: String? = null,
        ): HttpResponse<String> {
            val request = HttpRequest.newBuilder(URI("http://localhost:$port$path"))
            cookie?.let { request.header("Cookie", it) }
            return client.send(request.build(), BodyHandlers.ofString())
        }

        private fun HttpResponse<*>.cookies(): List<String> = headers().allValues("Set-Cookie")
    }

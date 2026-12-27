package xyz.robinjoon.flowbook.access.flow

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.web.server.LocalServerPort
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.util.Base64

/** 화면 파일은 누구나 받지만 데이터는 로그인해야 나간다. */
@AccessServerTest
class ScreenAccessTest
    @Autowired
    constructor(
        @param:LocalServerPort private val port: Int,
    ) {
        private val visitor = Browser(port)

        @ParameterizedTest
        @ValueSource(strings = ["/", "/index.html", "/spaces/memo", "/spaces/memo/kit", "/flows/f1/versions?version=2", "/connections"])
        fun `로그인하지 않아도 화면을 열고 같은 출처의 파일만 쓰게 한다`(path: String) {
            val page = visitor.get(path)

            assertThat(page.statusCode()).isEqualTo(200)
            assertThat(page.body()).contains("test page")
            assertThat(policyOf(page))
                .containsEntry("default-src", "'none'")
                .containsEntry("script-src", "'self'")
                .containsEntry("style-src", "'self'")
                .containsEntry("img-src", "'self'")
                .containsEntry("connect-src", "'self'")
                .containsEntry("base-uri", "'none'")
                .containsEntry("form-action", "'self'")
                .containsEntry("frame-ancestors", "'none'")
        }

        @Test
        fun `화면이 쓰는 파일은 로그인하지 않아도 받는다`() {
            assertThat(visitor.get("/assets/app-0000.js").statusCode()).isEqualTo(200)
            assertThat(visitor.get("/assets/gone.js").statusCode()).isEqualTo(404)
            assertThat(visitor.get("/icon.svg").statusCode()).isNotEqualTo(401)
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "/api/me", "/api/connections", "/api/unknown", "/api/forwarded", "/docs/index.html", "/actuator/info", "/unknown",
                "/connections/x", "/index.html/x", "/mcp",
            ],
        )
        fun `화면을 열어도 나머지는 로그인해야 한다`(path: String) {
            assertThat(visitor.get(path).statusCode()).isEqualTo(401)
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "/spaces/../api/me",
                "/spaces/%2e%2e/api/me",
                "/spaces/..;/api/me",
                "/spaces/x/..%2f..%2fapi/me",
                "/flows//api/me",
                "/assets/../docs/index.html",
                "/assets/%2e%2e/docs/index.html",
                "/assets/..%5cdocs/index.html",
                "/assets/%252e%252e/docs/index.html",
            ],
        )
        fun `열린 주소를 거쳐 닫힌 주소로 갈 수 없다`(path: String) {
            val status = rawStatus("GET $path")

            assertThat(status).describedAs(path).isIn(400, 401, 404)
        }

        @Test
        fun `열린 주소가 실수로 닫힌 주소로 넘겨도 로그인하지 않으면 막는다`() {
            val leaked = visitor.get("/spaces/mistake")

            assertThat(leaked.statusCode()).isEqualTo(401)
            assertThat(leaked.body()).doesNotContain("clientName", "[")
            assertThat(Browser(port).signedIn().get("/spaces/mistake").statusCode()).isEqualTo(200)
        }

        @Test
        fun `화면 주소도 읽기만 열려 있다`() {
            for (path in listOf("/", "/index.html", "/spaces/memo", "/connections")) {
                assertThat(visitor.submit(path).statusCode()).describedAs(path).isEqualTo(403)
                assertThat(visitor.delete(path).statusCode()).describedAs(path).isEqualTo(403)
            }
        }

        @Test
        fun `로그인하면 넘겨 받은 화면과 API 문서를 모두 본다`() {
            val owner = Browser(port).signedIn()

            assertThat(owner.get("/api/forwarded").body()).contains("test page")
            assertThat(owner.get("/spaces/memo").statusCode()).isEqualTo(200)
            assertThat(owner.get("/docs/index.html").headers().firstValue("Content-Security-Policy")).isEmpty()
        }

        @Test
        fun `로그인하고 없는 주소를 열면 화면이 없는 주소라고 알린다`() {
            val owner = Browser(port).signedIn()
            val page = owner.get("/unknown", "Accept" to "text/html")

            assertThat(page.statusCode()).isEqualTo(404)
            assertThat(page.body()).contains("test page")
            assertThat(policyOf(page)).containsEntry("script-src", "'self'")
            assertThat(owner.get("/api/unknown", "Accept" to "application/json").body()).doesNotContain("test page")
            assertThat(visitor.get("/unknown", "Accept" to "text/html").statusCode()).isEqualTo(401)
        }

        @Test
        fun `서버가 그리는 화면은 정해 둔 스타일만 허용한다`() {
            val page = visitor.get("/login")
            val style = page.body().substringAfter("<style>").substringBefore("</style>")
            val hash = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(style.toByteArray()))

            assertThat(policyOf(page))
                .containsEntry("default-src", "'none'")
                .containsEntry("style-src", "'sha256-$hash'")
                .doesNotContainKeys("script-src", "form-action")
        }

        /** 정책이 둘 이상이면 브라우저가 모두 적용하므로 하나만 있는지도 본다. */
        private fun policyOf(response: HttpResponse<String>): Map<String, String> =
            response
                .headers()
                .allValues("Content-Security-Policy")
                .single()
                .split("; ")
                .associate { it.substringBefore(' ') to it.substringAfter(' ') }

        private fun rawStatus(target: String): Int = rawRequest(port, target).substringAfter(' ').take(3).toInt()
    }

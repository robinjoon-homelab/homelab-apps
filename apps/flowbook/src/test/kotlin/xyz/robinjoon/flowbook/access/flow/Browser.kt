package xyz.robinjoon.flowbook.access.flow

import java.net.CookieManager
import java.net.HttpCookie
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers

/** 쿠키를 지키고 이동은 따라가지 않는다. 테스트가 이동할 주소를 직접 확인한다. */
class Browser(
    private val port: Int,
) {
    private val cookies = CookieManager()
    private val client = HttpClient.newBuilder().cookieHandler(cookies).build()

    fun cookie(name: String): String? =
        cookies.cookieStore.cookies
            .firstOrNull { it.name == name }
            ?.value

    /** 다른 브라우저에 쿠키를 복사한 상황을 만든다. */
    fun paste(
        name: String,
        value: String,
    ) = cookies.cookieStore.add(
        URI("http://localhost:$port/"),
        HttpCookie(name, value).apply {
            path = "/"
            version = 0
        },
    )

    fun get(
        path: String,
        vararg headers: Pair<String, String>,
    ): HttpResponse<String> = send(request(path, *headers).GET())

    fun delete(
        path: String,
        vararg headers: Pair<String, String>,
    ): HttpResponse<String> = send(request(path, *headers).DELETE())

    fun submit(
        path: String,
        vararg form: Pair<String, String>,
    ): HttpResponse<String> =
        send(request(path, "Content-Type" to "application/x-www-form-urlencoded").POST(BodyPublishers.ofString(encoded(*form))))

    fun json(
        path: String,
        body: String,
    ): HttpResponse<String> = send(request(path, "Content-Type" to "application/json").POST(BodyPublishers.ofString(body)))

    /** GitHub에서 [login] 계정으로 승인하고 돌아온 뒤의 응답이다. */
    fun signIn(login: String): HttpResponse<String> {
        val github = get("/oauth2/authorization/github").location()
        val state = github.substringAfter("state=").substringBefore('&')
        return get("/login/oauth2/code/github?code=$login&state=$state")
    }

    private fun request(
        path: String,
        vararg headers: Pair<String, String>,
    ): HttpRequest.Builder =
        HttpRequest.newBuilder(URI("http://localhost:$port$path")).apply {
            for ((name, value) in headers) header(name, value)
        }

    private fun send(request: HttpRequest.Builder): HttpResponse<String> = client.send(request.build(), BodyHandlers.ofString())
}

fun encoded(vararg parameters: Pair<String, String>): String =
    parameters.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, Charsets.UTF_8)}" }

/** 같은 서버의 주소는 경로만 돌려준다. */
fun HttpResponse<*>.location(): String =
    headers().firstValue("Location").orElseThrow().replace(Regex("^http://localhost:${uri().port}(?=/)"), "")

fun HttpResponse<String>.csrf(): String = requireNotNull(Regex("name=\"_csrf\" value=\"([^\"]+)\"").find(body())).groupValues[1]

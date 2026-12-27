package xyz.robinjoon.flowbook.access.domain.client

import xyz.robinjoon.flowbook.access.domain.InvalidAccessException
import java.net.URI

/**
 * 돌아갈 주소는 글자까지 같아야 한다. loopback http만 포트가 달라도 된다. Claude Code와 Codex 같은 설치형 클라이언트는
 * 운영체제가 골라 준 포트에서 응답을 기다린다(RFC 8252 7.3).
 */
internal object RedirectUris {
    private val loopbackHosts = setOf("localhost", "127.0.0.1", "[::1]")

    fun requireValid(uri: String): String {
        val parsed = parse(uri) ?: throw InvalidAccessException("redirect URI is not a URI: $uri")
        // https://trusted.example@evil.example처럼 앞부분만 보고 승인하게 만드는 주소를 받지 않는다.
        if (parsed.rawUserInfo != null || parsed.rawFragment != null || parsed.host.isNullOrBlank()) {
            throw InvalidAccessException("a redirect URI must name a host and have no credentials or fragment: $uri")
        }
        if (parsed.scheme != "https" && !isLoopback(parsed)) {
            throw InvalidAccessException("a redirect URI must be https or loopback http: $uri")
        }
        return uri
    }

    fun matches(
        registered: String,
        requested: String,
    ): Boolean {
        if (registered == requested) return true
        val expected = parse(registered) ?: return false
        val actual = parse(requested) ?: return false
        return isLoopback(expected) && withoutPort(expected) == withoutPort(actual)
    }

    private fun isLoopback(uri: URI): Boolean = uri.scheme == "http" && uri.host in loopbackHosts

    private fun withoutPort(uri: URI): List<String?> =
        listOf(uri.scheme, uri.rawUserInfo, uri.host, uri.rawPath, uri.rawQuery, uri.rawFragment)

    // 해석에 실패하면 URISyntaxException만 난다.
    private fun parse(uri: String): URI? = runCatching { URI(uri) }.getOrNull()
}

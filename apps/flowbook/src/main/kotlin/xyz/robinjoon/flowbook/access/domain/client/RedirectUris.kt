package xyz.robinjoon.flowbook.access.domain.client

import java.net.URI

/**
 * 돌아갈 주소는 글자까지 같아야 한다. loopback http만 포트가 달라도 된다. Claude Code와 Codex 같은 설치형 클라이언트는
 * 운영체제가 골라 준 포트에서 응답을 기다린다(RFC 8252 7.3).
 */
internal object RedirectUris {
    private const val MAX_COUNT = 10
    private const val MAX_LENGTH = 2_000
    private val loopbackHosts = setOf("localhost", "127.0.0.1", "[::1]")

    fun requireValid(uris: List<String>) {
        if (uris.isEmpty() || uris.size > MAX_COUNT) throw InvalidRedirectUriException("a client has 1 to $MAX_COUNT redirect URIs")
        uris.forEach(::requireValid)
    }

    private fun requireValid(uri: String) {
        // 승인 화면에 그대로 보이므로 다르게 읽히는 글자를 받지 않는다. 다른 글자는 퍼센트 인코딩으로 적는다(RFC 3986 2).
        if (uri.length > MAX_LENGTH || uri.any { it !in '!'..'~' }) {
            throw InvalidRedirectUriException("a redirect URI has at most $MAX_LENGTH visible ASCII characters")
        }
        val parsed = parse(uri) ?: throw InvalidRedirectUriException("redirect URI is not a URI: $uri")
        // https://trusted.example@evil.example처럼 앞부분만 보고 승인하게 만드는 주소를 받지 않는다.
        if (parsed.rawUserInfo != null || parsed.rawFragment != null || parsed.host.isNullOrBlank()) {
            throw InvalidRedirectUriException("a redirect URI must name a host and have no credentials or fragment: $uri")
        }
        if (parsed.scheme != "https" && !isLoopback(parsed)) {
            throw InvalidRedirectUriException("a redirect URI must be https or loopback http: $uri")
        }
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

    fun isLoopback(uri: String): Boolean = parse(uri)?.let(::isLoopback) == true

    private fun isLoopback(uri: URI): Boolean = uri.scheme == "http" && uri.host in loopbackHosts

    private fun withoutPort(uri: URI): List<String?> =
        listOf(uri.scheme, uri.rawUserInfo, uri.host, uri.rawPath, uri.rawQuery, uri.rawFragment)

    // 해석에 실패하면 URISyntaxException만 난다.
    private fun parse(uri: String): URI? = runCatching { URI(uri) }.getOrNull()
}

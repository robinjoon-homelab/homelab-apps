package xyz.robinjoon.flowbook.access.application.model

import java.net.URI

/** 사람과 MCP 클라이언트가 쓰는 이 서버의 주소가 [issuer]이고, 토큰은 [resource]에만 쓸 수 있다. */
class AccessSettings(
    owner: String,
    publicUrl: String,
) {
    private val owner = owner.trim()

    /** 브라우저가 Origin으로 보내는 값과 글자까지 같다. */
    val issuer: String = originOf(publicUrl.trim())
    val resource: String get() = "$issuer/mcp"
    val https: Boolean get() = issuer.startsWith("https://")

    init {
        require(this.owner.isNotEmpty()) { "Set access.owner to the GitHub login that may sign in." }
    }

    /** GitHub은 로그인 이름의 대소문자를 구분하지 않는다. */
    fun isOwner(login: String): Boolean = login.equals(owner, ignoreCase = true)

    /** resource는 보내지 않아도 되고, 같은 값을 두 번 보내는 클라이언트도 있다(RFC 8707). */
    fun accepts(resources: List<String>): Boolean = resources.all { it.trimEnd('/') == resource }

    private companion object {
        fun originOf(publicUrl: String): String {
            val uri = runCatching { URI(publicUrl) }.getOrNull()
            val host = uri?.host?.lowercase()
            val bare =
                uri != null && listOf(uri.rawUserInfo, uri.rawQuery, uri.rawFragment).all { it == null } && uri.rawPath in setOf("", "/")
            require(uri != null && bare && host != null && (uri.scheme == "https" || (uri.scheme == "http" && host == "localhost"))) {
                "Set access.public-url to an https address without a path. Plain http is allowed only for localhost."
            }
            val defaultPort = if (uri.scheme == "https") 443 else 80
            return "${uri.scheme}://$host" + if (uri.port == -1 || uri.port == defaultPort) "" else ":${uri.port}"
        }
    }
}

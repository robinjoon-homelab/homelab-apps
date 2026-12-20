package xyz.robinjoon.agentdocs.client

import java.net.URI

// 이전 브라우저 탭의 응답이 새 로그인 대기를 끝내지 않도록 전달 전에 걸러낸다.
internal class LoginRedirect(private val address: String, authorizationUrl: String) {
    val authorization = runCatching { URI(authorizationUrl) }.getOrNull()?.takeIf {
        it.host != null && it.rawUserInfo == null && it.rawFragment == null &&
            (it.scheme == "https" || it.scheme == "http" && it.host in setOf("localhost", "127.0.0.1"))
    } ?: error("로그인 주소가 올바르지 않습니다.")

    private val state = authorization.rawQuery.orEmpty().split('&')
        .singleOrNull { it.startsWith("state=") }
        ?.takeIf { it.matches(Regex("state=[A-Za-z0-9_-]{43}")) }
        ?: error("로그인 요청을 확인할 수 없습니다.")

    fun accepts(callback: String): Boolean {
        if (!callback.startsWith("$address?") || callback.length > 4096) return false
        val fields = callback.substringAfter('?').split('&')
        if (fields.size != 2 || state !in fields) return false
        val result = fields.singleOrNull { it != state } ?: return false
        return result.matches(Regex("code=[A-Za-z0-9_-]{43}")) ||
            result in setOf("error=access_denied", "error=not_allowed", "error=failed")
    }
}

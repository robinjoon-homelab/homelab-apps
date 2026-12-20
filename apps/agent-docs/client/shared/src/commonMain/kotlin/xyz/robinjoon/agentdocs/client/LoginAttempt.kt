package xyz.robinjoon.agentdocs.client

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

internal expect fun secureRandomBytes(): ByteArray

internal class LoginAttempt private constructor(
    val login: BrowserLogin,
    private val server: Server,
    private val verifier: String,
    val expectedSession: SessionSnapshot,
) {
    suspend fun complete(callbackUri: String): RemoteWorkspace {
        val code = validateCallback(callbackUri)
        val data = buildJsonObject {
            put("issuer", server.origin)
            put("redirectUri", login.redirectUri)
            put("state", login.state)
            put("code", code)
            put("verifier", verifier)
        }
        return server.exchange(data)
    }

    private fun validateCallback(uri: String): String {
        val invalid = "로그인 응답을 확인할 수 없습니다. 다시 시작하세요."
        require(uri.startsWith(login.redirectUri + "?") && '#' !in uri) { invalid }
        val fields = uri.substringAfter('?').split('&')
        require(fields.size == 2) { invalid }
        val query = fields.associate { it.substringBefore('=') to it.substringAfter('=', "") }
        require(query["state"] == login.state) { invalid }
        return when (query["error"]) {
            "not_allowed" -> error("이 GitHub 계정은 허용 목록에 없고 초대도 받지 않았습니다. 소유자에게 스페이스 초대를 요청하세요.")
            "access_denied" -> error("GitHub 로그인을 취소했습니다.")
            null -> query["code"]?.takeIf(TOKEN::matches) ?: error(invalid)
            else -> error("GitHub 로그인에 실패했습니다. 다시 시도하세요.")
        }
    }

    companion object {
        private const val ANDROID = "xyz.robinjoon.agentdocs.client://oauth/callback"
        private val LOOPBACK = Regex("""http://127\.0\.0\.1:([1-9][0-9]{0,4})/oauth/callback""")
        private val TOKEN = Regex("[a-zA-Z0-9_-]{43}")

        private fun random() = secureRandomBytes().toByteString().base64Url().trimEnd('=')

        suspend fun begin(server: Server, redirectUri: String, storage: SessionStorage): LoginAttempt {
            val port = LOOPBACK.matchEntire(redirectUri)?.groupValues?.get(1)?.toInt() ?: 0
            require(redirectUri == ANDROID || port in 1..65535) { "앱 복귀 주소가 잘못됐습니다." }
            val state = random()
            val verifier = random()
            val data = buildJsonObject {
                put("issuer", server.origin)
                put("redirectUri", redirectUri)
                put("state", state)
                put("challenge", verifier.encodeUtf8().sha256().base64Url().trimEnd('='))
                put("method", "S256")
            }
            server.prepareLogin()
            // 다른 창의 세션은 이번 로그인 성공 시 비교할 값일 뿐, 이 창이 로그아웃할 대상은 아니다.
            val expectedSession = storage.registration()
            val id = server.beginLogin(data)
            check(TOKEN.matches(id)) { "로그인 요청에 실패했습니다." }
            val url = "${server.origin}/oauth2/authorization/github?app=$id&state=$state"
            return LoginAttempt(BrowserLogin(url, redirectUri, state), server, verifier, expectedSession)
        }
    }
}

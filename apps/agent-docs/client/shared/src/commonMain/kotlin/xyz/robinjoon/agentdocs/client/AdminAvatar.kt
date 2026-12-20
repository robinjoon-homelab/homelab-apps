package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.http.isSuccess

// GitHub 요청에는 문서 서버 세션과 CSRF 쿠키를 보내지 않는다.
suspend fun ClientStore.adminAvatar(member: AdminMember): ByteArray {
    check(owner && login != null) { "접근 권한이 없습니다." }
    require(member.login.matches(Regex("[A-Za-z0-9-]{1,39}")))
    require(member.avatarUrl == "https://github.com/${member.login}.png")
    return HttpClient { install(HttpTimeout) { requestTimeoutMillis = 5000 } }.use { client ->
        val response = client.get(member.avatarUrl + "?size=56")
        check(response.status.isSuccess())
        response.body<ByteArray>()
    }
}

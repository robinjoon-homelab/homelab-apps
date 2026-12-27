package xyz.robinjoon.flowbook.access.application.port.output

import xyz.robinjoon.flowbook.access.domain.client.OAuthClient
import java.time.Instant

interface OAuthClientRepository {
    fun find(clientId: String): OAuthClient?

    /** 같은 ID가 있으면 바꾼다. */
    fun save(client: OAuthClient)

    /** 연결한 기록과 남은 인가 요청이 없고 [cutoff] 뒤로 쓰지 않은 클라이언트를 [limit]개까지 지운다. */
    fun deleteUnusedSince(
        cutoff: Instant,
        limit: Int,
    )
}

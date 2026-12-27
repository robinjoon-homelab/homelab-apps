package xyz.robinjoon.flowbook.access.application.port.output

import xyz.robinjoon.flowbook.access.domain.client.OAuthClient

interface OAuthClientRepository {
    fun find(clientId: String): OAuthClient?

    /** 같은 ID가 있으면 이름과 돌아갈 주소를 바꾼다. */
    fun save(client: OAuthClient)
}

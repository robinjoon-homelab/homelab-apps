package xyz.robinjoon.agentdocs.access.domain.authorization

import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope

// resource는 토큰을 사용할 MCP 서버다. requestedScope는 클라이언트 요청값으로 계정 권한을 부여하지 않는다.
data class AuthorizationAsk(
    val clientId: String,
    val redirectUri: String,
    val state: String?,
    val challenge: PkceChallenge,
    val resource: String,
    val requestedScope: ConnectionScope?,
)

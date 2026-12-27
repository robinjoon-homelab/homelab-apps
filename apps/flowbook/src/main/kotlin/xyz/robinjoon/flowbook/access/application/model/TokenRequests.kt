package xyz.robinjoon.flowbook.access.application.model

// 토큰 원문이 들어 있어 toString에 값이 나오는 data class로 만들지 않는다.
class CodeGrant(
    val clientId: String?,
    val code: String?,
    val verifier: String?,
    val redirectUri: String?,
    val resources: List<String>,
)

class RefreshGrant(
    val clientId: String?,
    val refreshToken: String?,
    val resources: List<String>,
)

/** [expiresIn]은 초 단위다. */
class TokenSet(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long,
    val scope: String,
)

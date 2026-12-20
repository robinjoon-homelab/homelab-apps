package xyz.robinjoon.agentdocs.access.application.model

// expiresIn은 초 단위다. scope는 유효한 공간 권한의 최댓값이며 개별 공간 접근을 보장하지 않는다.
class TokenSet(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long,
    val scope: String,
)

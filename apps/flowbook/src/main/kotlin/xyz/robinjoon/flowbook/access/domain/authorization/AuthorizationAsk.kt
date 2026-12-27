package xyz.robinjoon.flowbook.access.domain.authorization

import xyz.robinjoon.flowbook.access.domain.Permission

/** [requested]는 승인 화면에서 미리 골라 둘 값일 뿐이고, 실제 권한은 소유자가 정한다. */
data class AuthorizationAsk(
    val clientId: String,
    val redirectUri: String,
    val state: String?,
    val challenge: PkceChallenge,
    val requested: Permission?,
)

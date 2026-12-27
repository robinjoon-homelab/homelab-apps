package xyz.robinjoon.flowbook.access.application.model

import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequestId

sealed interface AuthorizationStart {
    data class Started(
        val request: AuthorizationRequestId,
    ) : AuthorizationStart

    data class RedirectWithError(
        val location: String,
    ) : AuthorizationStart

    /** 클라이언트나 돌아갈 주소를 믿을 수 없어서 브라우저를 돌려보내지 않는다(RFC 6749 4.1.2.1). */
    data class Rejected(
        val description: String,
    ) : AuthorizationStart
}

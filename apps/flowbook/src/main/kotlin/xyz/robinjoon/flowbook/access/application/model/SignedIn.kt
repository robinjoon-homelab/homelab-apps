package xyz.robinjoon.flowbook.access.application.model

import xyz.robinjoon.flowbook.application.model.Caller

/** [renewed]면 로그인 기간이 방금 늘었으므로 브라우저 쿠키도 다시 보내야 한다. */
data class SignedIn(
    val caller: Caller,
    val renewed: Boolean,
)

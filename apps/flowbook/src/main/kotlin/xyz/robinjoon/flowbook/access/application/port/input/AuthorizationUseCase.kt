package xyz.robinjoon.flowbook.access.application.port.input

import xyz.robinjoon.flowbook.access.application.model.AuthorizationStart
import xyz.robinjoon.flowbook.access.application.model.AuthorizationView
import xyz.robinjoon.flowbook.access.application.model.AuthorizeRequest
import xyz.robinjoon.flowbook.access.domain.Grant
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequestId

/** 기다리는 요청이 아니면 [AuthorizationRequestNotFoundException]이다. */
interface AuthorizationUseCase {
    fun begin(request: AuthorizeRequest): AuthorizationStart

    fun describe(id: AuthorizationRequestId): AuthorizationView

    /** 브라우저가 돌아갈 클라이언트 주소를 돌려준다. 일회용 코드가 붙어 있다. */
    fun approve(
        login: String,
        id: AuthorizationRequestId,
        grant: Grant,
    ): String

    /** 브라우저가 돌아갈 클라이언트 주소를 돌려준다. 거절했다는 오류가 붙어 있다. */
    fun deny(id: AuthorizationRequestId): String
}

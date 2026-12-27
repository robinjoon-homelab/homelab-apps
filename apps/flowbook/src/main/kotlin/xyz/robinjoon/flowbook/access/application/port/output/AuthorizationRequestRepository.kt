package xyz.robinjoon.flowbook.access.application.port.output

import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequest
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequestId
import java.time.Instant

interface AuthorizationRequestRepository {
    fun add(request: AuthorizationRequest)

    fun update(request: AuthorizationRequest)

    fun find(id: AuthorizationRequestId): AuthorizationRequest?

    /** 승인과 거절이 겹쳐도 하나만 결정하도록 행을 잠근다. */
    fun findForUpdate(id: AuthorizationRequestId): AuthorizationRequest?

    /** 같은 코드를 동시에 교환해도 한 번만 성공하도록 행을 잠근다. 이미 쓴 코드도 찾는다. */
    fun findByCodeForUpdate(hash: TokenHash): AuthorizationRequest?

    /** 결정과 관계없이 [at]에 이미 만료된 요청을 [limit]개까지 지운다. */
    fun deleteExpired(
        at: Instant,
        limit: Int,
    )
}

package xyz.robinjoon.flowbook.access.domain.authorization

import xyz.robinjoon.flowbook.domain.AggregateRoot
import java.time.Duration
import java.time.Instant

/** 승인 화면부터 토큰 교환까지 한 번의 연결 시도. 소유자를 10분 기다리고, 승인한 코드도 10분 안에 한 번만 바꿀 수 있다. */
@AggregateRoot
@ConsistentCopyVisibility
data class AuthorizationRequest private constructor(
    val id: AuthorizationRequestId,
    val ask: AuthorizationAsk,
    val decision: AuthorizationDecision,
    val expiresAt: Instant,
) {
    fun isOpenAt(at: Instant): Boolean = decision == AuthorizationDecision.Pending && at < expiresAt

    fun approve(
        approval: Approval,
        at: Instant,
    ): AuthorizationRequest {
        check(isOpenAt(at)) { "the authorization request is no longer waiting for a decision" }
        return copy(decision = AuthorizationDecision.Approved(approval), expiresAt = at.plus(lifetime))
    }

    fun deny(at: Instant): AuthorizationRequest {
        check(isOpenAt(at)) { "the authorization request is no longer waiting for a decision" }
        return copy(decision = AuthorizationDecision.Denied)
    }

    /** 코드를 쓴 요청과 승인 내용을 돌려준다. 토큰 요청은 인가 요청에서 보낸 값을 그대로 다시 보내야 한다. */
    fun exchange(
        exchange: CodeExchange,
        at: Instant,
    ): Pair<AuthorizationRequest, Approval> {
        val approved =
            decision as? AuthorizationDecision.Approved ?: throw CodeRefusedException("the code was already used or never approved")
        when {
            at >= expiresAt -> throw CodeRefusedException("the code expired")
            approved.approval.codeHash != exchange.codeHash -> throw CodeRefusedException("the code does not match")
            exchange.clientId != ask.clientId -> throw CodeRefusedException("the code was issued to another client")
            exchange.redirectUri != ask.redirectUri -> throw CodeRefusedException("redirect_uri differs from the authorization request")
            !ask.challenge.matches(exchange.verifier) -> throw CodeRefusedException("code_verifier does not match the code_challenge")
        }
        return copy(decision = AuthorizationDecision.Exchanged) to approved.approval
    }

    companion object {
        private val lifetime: Duration = Duration.ofMinutes(10)

        fun start(
            id: AuthorizationRequestId,
            ask: AuthorizationAsk,
            at: Instant,
        ): AuthorizationRequest = AuthorizationRequest(id, ask, AuthorizationDecision.Pending, at.plus(lifetime))

        fun restore(
            id: AuthorizationRequestId,
            ask: AuthorizationAsk,
            decision: AuthorizationDecision,
            expiresAt: Instant,
        ): AuthorizationRequest = AuthorizationRequest(id, ask, decision, expiresAt)
    }
}

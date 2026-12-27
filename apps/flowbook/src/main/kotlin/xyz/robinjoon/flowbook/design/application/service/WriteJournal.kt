package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.RequestMark
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.Revision
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.input.OperationReusedException
import xyz.robinjoon.flowbook.design.application.port.output.OperationStore
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** 저장 요청을 누가 언제 했는지 남기고, 응답을 잃고 다시 보낸 요청에는 처음 결과를 돌려준다. */
class WriteJournal(
    private val operations: OperationStore,
    private val clock: Clock,
) {
    fun now(): Instant = clock.instant()

    fun revision(
        requester: Requester,
        summary: String?,
    ) = Revision(summary, requester.login, requester.client, now())

    /** 저장과 같은 트랜잭션에서 불러야 저장이 취소될 때 기록도 함께 사라진다. */
    fun once(
        requester: Requester,
        mark: RequestMark?,
        action: () -> Receipt,
    ): Receipt {
        if (mark == null) return action()
        val done = operations.claim(requester.key, mark, now())
        if (done == null) {
            // 저장 한 번이 기록 하나를 남기고 여러 개를 치우므로 주기 작업이 없어도 쌓이지 않는다.
            operations.forget(now() - remembered, FORGOTTEN_AT_ONCE)
            return action().also { operations.complete(requester.key, mark, it) }
        }
        if (done.fingerprint != mark.fingerprint) throw OperationReusedException()
        // 결과를 받은 뒤에 권한을 잃었을 수 있다.
        if (!requester.sees(done.receipt.space)) throw NotFoundException("flow")
        return done.receipt
    }

    private companion object {
        const val FORGOTTEN_AT_ONCE = 100
        val remembered: Duration = Duration.ofDays(7)
    }
}

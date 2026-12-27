package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.RequestMark
import java.time.Instant

/** 이미 저장한 요청의 결과. */
data class DoneOperation(
    val fingerprint: String,
    val receipt: Receipt,
)

interface OperationStore {
    /**
     * 처음 보는 요청이면 자리를 잡고 null을 준다. 같은 요청이 동시에 들어오면 먼저 온 쪽이 끝날 때까지 기다린다.
     * 저장이 취소되면 자리도 사라져 다시 보낼 수 있다.
     */
    fun claim(
        requester: String,
        mark: RequestMark,
        at: Instant,
    ): DoneOperation?

    fun complete(
        requester: String,
        mark: RequestMark,
        receipt: Receipt,
    )
}

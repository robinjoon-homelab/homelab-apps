package xyz.robinjoon.flowbook.design.application.port.input

import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.flow
import xyz.robinjoon.flowbook.design.application.model.RequestMark
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.ThreadAction
import xyz.robinjoon.flowbook.design.application.model.ThreadOutcome
import xyz.robinjoon.flowbook.design.application.model.ThreadRow
import xyz.robinjoon.flowbook.design.application.model.ThreadView
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus

/** 흐름에 단 댓글을 읽고 쓴다. */
interface DiscussUseCase {
    /** 오래된 것부터 준다. */
    fun list(
        requester: Requester,
        flow: FlowId,
    ): List<ThreadView>

    /** 볼 수 있는 모든 흐름에서 최근에 바뀐 [limit]개를 준다. [status]가 null이면 가리지 않는다. */
    fun latest(
        requester: Requester,
        status: ThreadStatus?,
        limit: Int,
    ): List<ThreadRow>

    /** 바뀐 스레드를 준다. 마지막 댓글을 지웠으면 댓글이 비어 있다. */
    fun discuss(
        requester: Requester,
        action: ThreadAction,
    ): ThreadView

    /** 다시 보낸 요청은 되풀이하지 않고 지금 스레드를 준다. */
    fun discuss(
        requester: Requester,
        action: ThreadAction,
        mark: RequestMark,
    ): ThreadOutcome
}

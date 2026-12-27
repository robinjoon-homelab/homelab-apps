package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.flow
import xyz.robinjoon.flowbook.design.application.model.AnchoredThread
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus

/** 스레드를 바꾸지 않고 세거나 모아 본다. */
interface ThreadListStore {
    /** 상태마다 센 수. 없는 상태는 들어 있지 않다. */
    fun count(flow: FlowId): Map<ThreadStatus, Int>

    /** 휴지통에 없는 흐름에서 최근에 바뀐 것부터 준다. [spaces]와 [status]가 null이면 가리지 않는다. */
    fun latest(
        spaces: Set<SpaceId>?,
        status: ThreadStatus?,
        limit: Int,
    ): List<AnchoredThread>
}

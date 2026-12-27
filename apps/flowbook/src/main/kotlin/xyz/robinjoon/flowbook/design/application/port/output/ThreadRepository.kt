package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.thread.CommentId
import xyz.robinjoon.flowbook.design.domain.thread.Thread
import xyz.robinjoon.flowbook.design.domain.thread.ThreadId

/** 바꾸기 전에 흐름을 잠가야 한다. 한 흐름의 스레드는 그 흐름의 줄 하나로 차례를 정한다. */
interface ThreadRepository {
    fun flowOf(id: ThreadId): FlowId?

    fun threadOf(id: CommentId): ThreadId?

    fun find(id: ThreadId): Thread?

    /** 오래된 것부터 준다. */
    fun ofFlow(flow: FlowId): List<Thread>

    fun add(thread: Thread)

    fun save(thread: Thread)

    fun remove(thread: Thread)
}

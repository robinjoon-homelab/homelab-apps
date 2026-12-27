package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.thread.CommentId
import xyz.robinjoon.flowbook.design.domain.thread.TargetState
import xyz.robinjoon.flowbook.design.domain.thread.Thread
import xyz.robinjoon.flowbook.design.domain.thread.ThreadId

/** 스레드에 하는 일. 모두 댓글 권한이 있으면 할 수 있고, 누구의 댓글인지와 누가 연 스레드인지에 따라 막힌다. */
sealed interface ThreadAction {
    /** [version]은 그때 보고 있던 버전이다. null이면 지금 버전이다. */
    data class Open(
        val flow: FlowId,
        val version: Int?,
        val node: NodeId?,
        val element: ElementId?,
        val body: String,
    ) : ThreadAction

    /** [answered]면 답하면서 답변함으로 바꾼다. */
    data class Reply(
        val thread: ThreadId,
        val body: String,
        val answered: Boolean = false,
    ) : ThreadAction

    data class Answer(
        val thread: ThreadId,
    ) : ThreadAction

    data class Resolve(
        val thread: ThreadId,
    ) : ThreadAction

    data class Reopen(
        val thread: ThreadId,
    ) : ThreadAction

    data class EditComment(
        val comment: CommentId,
        val body: String,
    ) : ThreadAction

    data class DeleteComment(
        val comment: CommentId,
    ) : ThreadAction
}

/** 스레드와 그 자리의 지금 모습. [node]와 [element]는 대상이 남아 있을 때만 있다. */
data class ThreadView(
    val thread: Thread,
    val target: TargetState,
    val node: Node? = null,
    val element: Markup? = null,
)

/** 여러 흐름에서 모은 스레드 하나. */
data class ThreadRow(
    val thread: ThreadView,
    val flow: FlowId,
    val title: String,
    val space: SpaceRow,
)

/** 저장소가 한 번에 읽어 온 스레드. [then]은 댓글을 단 버전의 흐름이고, 둘 다 디자인 시스템 없이 되살린 것이다. */
data class AnchoredThread(
    val thread: Thread,
    val then: Flow,
    val now: Flow,
    val space: SpaceRow,
)

/** 스레드가 바뀌면 값이 달라지는 표시. 본문을 읽지 않고 바뀌었는지 알 수 있다. */
data class DiscussionMark(
    val version: Int,
    val discussion: Int,
)

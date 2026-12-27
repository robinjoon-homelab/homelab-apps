package xyz.robinjoon.flowbook.design.domain.thread

import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.edited
import xyz.robinjoon.flowbook.design.domain.snapshot
import xyz.robinjoon.flowbook.domain.AggregateRoot
import java.time.Instant

enum class ThreadStatus {
    OPEN,

    /** 에이전트가 답했고 사람이 아직 확인하지 않았다. */
    ANSWERED,
    RESOLVED,
}

/** 댓글을 단 자리. 둘 다 비면 흐름 전체다. [version]은 그때 보고 있던 버전이라 지금과 견줄 수 있다. */
data class Anchor(
    val version: Int,
    val node: NodeId? = null,
    val element: ElementId? = null,
) {
    init {
        require(element == null || node != null) { "An element needs its node." }
    }
}

/** 오간 말과 그 결과. [answers]는 이 스레드에 답해 저장한 흐름의 버전이고, [changedAt]은 말이나 상태가 마지막으로 바뀐 때다. */
data class Talk(
    val status: ThreadStatus,
    val comments: List<Comment>,
    val answers: List<Int>,
    val changedAt: Instant,
)

/** 저장한 스레드를 되살릴 때 쓰는 값. */
data class ThreadSnapshot(
    val id: ThreadId,
    val flow: FlowId,
    val anchor: Anchor,
    val byAgent: Boolean,
    val talk: Talk,
)

/**
 * 한 자리에 대한 이야기. 할 수 없는 일을 부르면 null을 준다.
 *
 * 에이전트는 일을 마쳤다고 알릴 수만 있다. 사람이 연 이야기를 끝낼지는 사람이 정한다.
 */
@AggregateRoot
class Thread private constructor(
    private val stored: ThreadSnapshot,
) {
    val id: ThreadId get() = stored.id
    val flow: FlowId get() = stored.flow
    val anchor: Anchor get() = stored.anchor
    val byAgent: Boolean get() = stored.byAgent
    val status: ThreadStatus get() = stored.talk.status
    val comments: List<Comment> get() = stored.talk.comments
    val answers: List<Int> get() = stored.talk.answers
    val changedAt: Instant get() = stored.talk.changedAt

    /** 사람이 말을 더하면 다시 열린다. 에이전트의 답은 상태를 바꾸지 않고, 해결한 뒤에는 더할 수 없다. */
    fun reply(comment: Comment): Thread? =
        when {
            !comment.author.agent -> with(comment.at, ThreadStatus.OPEN, comments + comment)
            status == ThreadStatus.RESOLVED -> null
            else -> with(comment.at, comments = comments + comment)
        }

    /**
     * [read]까지 읽고 답했다고 알린다. 그 뒤에 사람이 말을 더했으면 열어 둔다. 답변함으로 바꾸면 에이전트가 읽지 못한 말이
     * 답한 것으로 보인다.
     */
    fun answered(
        read: CommentId,
        at: Instant,
    ): Thread? =
        when {
            status == ThreadStatus.RESOLVED -> null
            unreadAfter(read)?.isEmpty() == true -> with(at, ThreadStatus.ANSWERED)
            else -> this
        }

    /** [read] 뒤에 사람이 더한 말. 그 댓글이 없으면 어디까지 읽었는지 알 수 없어 null이다. */
    fun unreadAfter(read: CommentId): List<Comment>? {
        val last = comments.indexOfFirst { it.id == read }
        return if (last < 0) null else comments.drop(last + 1).filterNot { it.author.agent }
    }

    fun resolve(
        by: Author,
        at: Instant,
    ): Thread? = if (by.agent && !byAgent) null else with(at, ThreadStatus.RESOLVED)

    fun reopen(at: Instant): Thread = with(at, ThreadStatus.OPEN)

    fun edit(
        comment: CommentId,
        by: Author,
        body: String,
        at: Instant,
    ): Thread? = own(comment, by)?.let { mine -> with(at, comments = comments.map { if (it == mine) mine.edited(body, at) else it }) }

    /** 마지막 댓글을 지우면 댓글이 없는 스레드를 준다. 그런 스레드는 저장하지 말고 없애야 한다. */
    fun remove(
        comment: CommentId,
        by: Author,
        at: Instant,
    ): Thread? = own(comment, by)?.let { with(at, comments = comments - it) }

    fun answeredWith(version: Int): Thread = talking(stored.talk.copy(answers = (answers + version).distinct().snapshot()))

    private fun own(
        comment: CommentId,
        by: Author,
    ): Comment? = comments.firstOrNull { it.id == comment && it.author.key == by.key }

    private fun with(
        at: Instant,
        status: ThreadStatus = this.status,
        comments: List<Comment> = this.comments,
    ) = talking(Talk(status, comments.snapshot(), answers, at))

    private fun talking(talk: Talk) = Thread(stored.copy(talk = talk))

    companion object {
        fun start(
            id: ThreadId,
            flow: FlowId,
            anchor: Anchor,
            first: Comment,
        ): Thread {
            val talk = Talk(ThreadStatus.OPEN, listOf(first).snapshot(), emptyList(), first.at)
            return Thread(ThreadSnapshot(id, flow, anchor, first.author.agent, talk))
        }

        fun restore(stored: ThreadSnapshot): Thread {
            val talk = stored.talk
            require(talk.comments.isNotEmpty()) { "Stored thread ${stored.id} has no comment." }
            return Thread(stored.copy(talk = talk.copy(comments = talk.comments.snapshot(), answers = talk.answers.snapshot())))
        }
    }
}

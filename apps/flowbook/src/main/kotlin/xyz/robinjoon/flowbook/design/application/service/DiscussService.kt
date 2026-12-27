package xyz.robinjoon.flowbook.design.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.design.application.model.Answer
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.RequestMark
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.ThreadAction
import xyz.robinjoon.flowbook.design.application.model.ThreadOutcome
import xyz.robinjoon.flowbook.design.application.model.ThreadRow
import xyz.robinjoon.flowbook.design.application.model.ThreadView
import xyz.robinjoon.flowbook.design.application.port.input.DiscussUseCase
import xyz.robinjoon.flowbook.design.application.port.input.ForbiddenException
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.input.ResolvedException
import xyz.robinjoon.flowbook.design.application.port.input.TrashedException
import xyz.robinjoon.flowbook.design.application.port.output.FlowRepository
import xyz.robinjoon.flowbook.design.application.port.output.ThreadListStore
import xyz.robinjoon.flowbook.design.application.port.output.ThreadRepository
import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.thread.Anchor
import xyz.robinjoon.flowbook.design.domain.thread.Author
import xyz.robinjoon.flowbook.design.domain.thread.Comment
import xyz.robinjoon.flowbook.design.domain.thread.CommentId
import xyz.robinjoon.flowbook.design.domain.thread.Thread
import xyz.robinjoon.flowbook.design.domain.thread.ThreadId
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus
import java.time.Instant
import java.util.UUID

@Transactional
class DiscussService(
    private val threads: ThreadRepository,
    private val summaries: ThreadListStore,
    private val flows: FlowRepository,
    private val journal: WriteJournal,
) : DiscussUseCase {
    override fun list(
        requester: Requester,
        flow: FlowId,
    ): List<ThreadView> {
        val now = flows.find(flow).seenBy(requester)
        val found = threads.ofFlow(now.id)
        val past = earlier(now, found.map { it.anchor.version }.toSet())
        return found.map { view(it, past.getValue(it.anchor.version), now) }
    }

    override fun latest(
        requester: Requester,
        status: ThreadStatus?,
        limit: Int,
    ): List<ThreadRow> =
        summaries.latest(requester.spaces, status, limit).map {
            ThreadRow(view(it.thread, it.then, it.now), it.now.id, it.now.label.title, it.space)
        }

    override fun discuss(
        requester: Requester,
        action: ThreadAction,
    ): ThreadView {
        val (flow, thread) = apply(requester, action)
        return view(thread, earlier(flow, setOf(thread.anchor.version)).getValue(thread.anchor.version), flow)
    }

    override fun discuss(
        requester: Requester,
        action: ThreadAction,
        mark: RequestMark,
    ): ThreadOutcome {
        val receipt =
            journal.once(requester, mark) {
                val (flow, thread) = apply(requester, action)
                Receipt(flow.space, created = thread.id.value)
            }
        val thread = receipt.created?.let { threads.find(ThreadId(it)) } ?: throw NotFoundException("thread")
        val read =
            when (action) {
                is ThreadAction.Reply -> action.read
                is ThreadAction.Answer -> action.read
                else -> null
            }
        return ThreadOutcome(thread, read?.let(thread::unreadAfter).orEmpty())
    }

    private fun apply(
        requester: Requester,
        action: ThreadAction,
    ): Pair<Flow, Thread> {
        val now = journal.now()
        val by = requester.author
        return when (action) {
            is ThreadAction.Open -> {
                open(requester, action)
            }

            is ThreadAction.Reply -> {
                change(requester, action.thread) { reply(it, action, by, now) }
            }

            is ThreadAction.Answer -> {
                change(requester, action.thread) { it.readUpTo(action.read).answered(action.read, now) }
            }

            is ThreadAction.Resolve -> {
                change(requester, action.thread) { it.resolve(by, now) ?: throw ForbiddenException() }
            }

            is ThreadAction.Reopen -> {
                change(requester, action.thread) { it.reopen(now) }
            }

            is ThreadAction.EditComment -> {
                comment(requester, action.comment) { it.edit(action.comment, by, action.body, now) }
            }

            is ThreadAction.DeleteComment -> {
                comment(requester, action.comment) { it.remove(action.comment, by, now) }
            }
        }
    }

    private fun open(
        requester: Requester,
        action: ThreadAction.Open,
    ): Pair<Flow, Thread> {
        val flow = writable(requester, action.flow, "flow")
        if (action.element != null && action.node == null) throw InvalidValueException("node")
        val anchor = Anchor(action.version ?: flow.version, action.node, action.element)
        val seen = earlier(flow, setOf(anchor.version))[anchor.version] ?: throw NotFoundException("version")
        if (anchor.targetIn(seen) == null) throw NotFoundException(if (action.element == null) "node" else "el")
        val first = comment(requester.author, action.body, journal.now())
        return flow to Thread.start(ThreadId(UUID.randomUUID()), flow.id, anchor, first).also(threads::add)
    }

    private fun comment(
        requester: Requester,
        id: CommentId,
        change: (Thread) -> Thread?,
    ): Pair<Flow, Thread> =
        change(requester, threads.threadOf(id) ?: throw NotFoundException("comment")) { change(it) ?: throw ForbiddenException() }

    // 흐름을 잠근 뒤에 스레드를 읽는다. 잠그기 전에 읽은 스레드는 그사이에 바뀌었을 수 있다.
    private fun change(
        requester: Requester,
        id: ThreadId,
        change: (Thread) -> Thread?,
    ): Pair<Flow, Thread> {
        val flow = writable(requester, threads.flowOf(id) ?: throw NotFoundException("thread"), "thread")
        val thread = threads.find(id) ?: throw NotFoundException("thread")
        val changed = change(thread) ?: throw ResolvedException()
        if (changed.comments.isEmpty()) threads.remove(changed) else threads.save(changed)
        return flow to changed
    }

    private fun writable(
        requester: Requester,
        id: FlowId,
        what: String,
    ): Flow {
        val flow = flows.lock(id)?.takeIf { requester.sees(it.space) } ?: throw NotFoundException(what)
        if (!requester.commenter) throw ForbiddenException()
        if (flow.trashedAt != null) throw TrashedException()
        return flow
    }

    private fun comment(
        by: Author,
        body: String,
        at: Instant,
    ) = Comment.write(CommentId(UUID.randomUUID()), by, body, at)

    private fun reply(
        thread: Thread,
        action: ThreadAction.Reply,
        by: Author,
        at: Instant,
    ): Thread? {
        val read = action.read
        if (read != null) thread.readUpTo(read)
        val replied = thread.reply(comment(by, action.body, at))
        return if (action.answered && read != null) replied?.answered(read, at) else replied
    }

    private fun Thread.readUpTo(comment: CommentId): Thread = also { unreadAfter(comment) ?: throw NotFoundException("last") }

    /** 지금 버전은 다시 읽지 않는다. 없는 버전은 들어 있지 않다. */
    private fun earlier(
        now: Flow,
        versions: Set<Int>,
    ): Map<Int, Flow> {
        val others = versions - now.version
        val contents = if (others.isEmpty()) emptyMap() else flows.contentsAt(now.id, others)
        return contents.mapValues { (version, content) -> now.asOf(version, content) } + (now.version to now)
    }

    private fun view(
        thread: Thread,
        then: Flow,
        now: Flow,
    ): ThreadView {
        val anchor = thread.anchor
        val element =
            anchor.node
                ?.let(now::drawn)
                ?.placed()
                ?.firstOrNull { it.id == anchor.element }
        val markup = element?.let { MarkupWriter(now.content.kit).write(listOf(it)).single() }
        return ThreadView(thread, anchor.stateIn(then, now), anchor.node?.let(now.graph::node), markup)
    }
}

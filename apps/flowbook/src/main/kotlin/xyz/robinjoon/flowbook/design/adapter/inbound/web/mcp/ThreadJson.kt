package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.application.model.ThreadOutcome
import xyz.robinjoon.flowbook.design.application.model.ThreadView
import xyz.robinjoon.flowbook.design.domain.thread.Comment

/** 스레드와 댓글을 짧게 적는다. */
internal object ThreadJson {
    private const val MAX_TEXT = 500
    private const val MAX_LOOK = 300
    private const val MAX_ANSWERS = 20
    private const val RECENT_BYTES = 2_000
    private const val UNREAD_BYTES = 6_000

    /** 최근 댓글만 담는다. 하나는 늘 들어 있다. */
    fun brief(view: ThreadView): Map<String, Any> = head(view) + recent(view.thread.comments, RECENT_BYTES)

    /** 댓글을 뺀 나머지. */
    fun head(view: ThreadView): Map<String, Any> {
        val thread = view.thread
        return compact(
            "id" to thread.id.toString(),
            "status" to thread.status.code,
            "at" to listOfNotNull(thread.anchor.node, thread.anchor.element).joinToString("/").ifEmpty { null },
            "version" to thread.anchor.version,
            "target" to view.target.code,
            "now" to now(view),
            "answered_by" to thread.answers.takeLast(MAX_ANSWERS),
        )
    }

    /** 읽었다고 한 뒤에 사람이 더한 말이 있으면 함께 준다. 답은 저장됐지만 스레드는 열려 있다. */
    fun outcome(outcome: ThreadOutcome): Map<String, Any> {
        val status = mapOf("status" to outcome.thread.status.code)
        if (outcome.unread.isEmpty()) return status
        val unread = recent(outcome.unread, UNREAD_BYTES)
        return status + ("new" to unread.getValue("comments")) + (unread - "comments")
    }

    // 클라이언트 이름은 스스로 적은 것이라 사람 이름과 같을 수 있다. 사람의 말과 섞이지 않게 이름표를 나눈다.
    fun comment(
        comment: Comment,
        text: String,
    ): Map<String, String> =
        mapOf((if (comment.author.agent) "agent" else "person") to (comment.author.client ?: comment.author.login), "text" to text)

    private fun recent(
        comments: List<Comment>,
        limit: Int,
    ): Map<String, Any> {
        val written = comments.asReversed().map { comment(it, it.body.take(MAX_TEXT)) }
        val sizes = written.runningFold(0) { size, comment -> size + jsonSize(comment) }.drop(1)
        val shown = sizes.count { it <= limit }.coerceAtLeast(1)
        val earlier = comments.size - shown
        return compact(
            "comments" to written.take(shown).asReversed(),
            "earlier" to earlier.takeIf { it > 0 },
            "cut" to comments.takeLast(shown).any { it.body.length > MAX_TEXT },
            "last" to comments.last().id.toString(),
        )
    }

    private fun now(view: ThreadView): String? {
        val node = view.node ?: return null
        if (view.thread.anchor.element == null) return node.description.name
        return view.element?.let { listOf(it).toText().take(MAX_LOOK) }
    }
}

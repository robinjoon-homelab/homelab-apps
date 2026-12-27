package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.application.model.ThreadView
import xyz.robinjoon.flowbook.design.domain.thread.Comment

/** 스레드 하나를 짧게 적는다. [full]이 아니면 긴 댓글을 자르고 `cut`을 붙인다. */
internal object ThreadJson {
    private const val MAX_TEXT = 500
    private const val MAX_LOOK = 300

    fun write(
        view: ThreadView,
        full: Boolean,
    ): Map<String, Any> {
        val thread = view.thread
        val limit = if (full) Int.MAX_VALUE else MAX_TEXT
        return compact(
            "id" to thread.id.toString(),
            "status" to thread.status.code,
            "at" to listOfNotNull(thread.anchor.node, thread.anchor.element).joinToString("/").ifEmpty { null },
            "version" to thread.anchor.version,
            "target" to view.target.code,
            "now" to now(view),
            "comments" to thread.comments.map { comment(it, limit) },
            "cut" to thread.comments.any { it.body.length > limit },
            "answered_by" to thread.answers,
        )
    }

    // 클라이언트 이름은 스스로 적은 것이라 사람 이름과 같을 수 있다. 사람의 말과 섞이지 않게 이름표를 나눈다.
    private fun comment(
        comment: Comment,
        limit: Int,
    ) = mapOf(
        (if (comment.author.agent) "agent" else "person") to (comment.author.client ?: comment.author.login),
        "text" to comment.body.take(limit),
    )

    private fun now(view: ThreadView): String? {
        val node = view.node ?: return null
        if (view.thread.anchor.element == null) return node.description.name
        return view.element?.let { listOf(it).toText().take(MAX_LOOK) }
    }
}

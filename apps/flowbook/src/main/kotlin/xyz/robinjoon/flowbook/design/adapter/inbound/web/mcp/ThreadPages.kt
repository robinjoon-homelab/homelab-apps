package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.application.model.ThreadView
import xyz.robinjoon.flowbook.design.domain.thread.Comment
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus

/** 댓글 목록을 [MAX_BYTES] 안에서 나눠 준다. 남은 것이 있으면 `next`를 주고, 그 값을 `cursor`로 받아 이어서 준다. */
internal object ThreadPages {
    private const val MAX_BYTES = 8_000
    private const val MAX_THREADS = 20

    // 목록을 감싸는 이름과 `next`, `total`이 차지하는 자리.
    private const val WRAPPING = 200

    /** 답한 스레드는 다음 쪽을 물을 때 [kept]에서 빠져 있을 수 있어, 거르기 전의 자리에서 이어 간다. */
    fun threads(
        views: List<ThreadView>,
        kept: Set<ThreadStatus>,
        cursor: String?,
    ): Map<String, Any> {
        val start = if (cursor == null) 0 else views.indexOfFirst { it.thread.id.toString() == cursor } + 1
        if (cursor != null && start == 0) throw invalidCursor()
        val left = views.drop(start).filter { it.thread.status in kept }
        val written = left.take(MAX_THREADS).map(ThreadJson::brief)
        val sizes = written.runningFold(WRAPPING) { size, thread -> size + jsonSize(thread) + 1 }.drop(1)
        val shown = sizes.count { it <= MAX_BYTES }.coerceAtLeast(minOf(1, written.size))
        return mapOf("threads" to written.take(shown), "total" to views.count { it.thread.status in kept }) +
            compact("next" to left.getOrNull(shown - 1)?.takeIf { shown < left.size }?.let { it.thread.id.toString() })
    }

    /** 스레드 하나를 처음부터 모두 준다. 댓글 하나가 한 쪽보다 길면 글 가운데에서 나눈다. */
    fun comments(
        view: ThreadView,
        cursor: String?,
    ): Map<String, Any> {
        val comments = view.thread.comments
        val from = position(comments, cursor)
        val head = ThreadJson.head(view)
        val room = MAX_BYTES - WRAPPING - jsonSize(head)
        val left = comments.drop(from.index).mapIndexed { index, it -> it to if (index == 0) it.body.drop(from.offset) else it.body }
        val written = left.map { (comment, text) -> ThreadJson.comment(comment, text) }
        val whole = written.runningFold(0) { size, comment -> size + jsonSize(comment) + 1 }.drop(1).count { it <= room }
        val read = compact("last" to left.getOrNull(whole - 1)?.let { it.first.id.toString() })
        if (whole == 0) {
            val (comment, text) = left.first()
            val part = fitting(comment, text, room)
            return page(head, listOf(ThreadJson.comment(comment, part)), read, Position(from.index, from.offset + part.length).of(comments))
        }
        val next = Position(from.index + whole, 0).takeIf { it.index < comments.size }
        return page(head, written.take(whole), read, next?.of(comments))
    }

    private fun page(
        head: Map<String, Any>,
        comments: List<Map<String, String>>,
        read: Map<String, Any>,
        next: String?,
    ): Map<String, Any> = mapOf("threads" to listOf(head + ("comments" to comments) + read)) + compact("next" to next)

    private data class Position(
        val index: Int,
        val offset: Int,
    ) {
        fun of(comments: List<Comment>): String = "${comments[index].id}:$offset"
    }

    private fun position(
        comments: List<Comment>,
        cursor: String?,
    ): Position {
        if (cursor == null) return Position(0, 0)
        val index = comments.indexOfFirst { it.id.toString() == cursor.substringBefore(':') }
        val offset = cursor.substringAfter(':', "").toIntOrNull()
        // 댓글을 고쳐 짧아졌으면 그 자리는 이제 없다.
        if (index < 0 || offset == null || offset !in 0..comments[index].body.length) throw invalidCursor()
        return Position(index, offset)
    }

    // 두 칸을 쓰는 글자의 가운데를 자르지 않는다.
    private fun fitting(
        comment: Comment,
        text: String,
        room: Int,
    ): String {
        var low = 1
        var high = text.length
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (jsonSize(ThreadJson.comment(comment, text.take(middle))) <= room) low = middle else high = middle - 1
        }
        return if (text[low - 1].isHighSurrogate() && low > 1) text.take(low - 1) else text.take(low)
    }

    private fun invalidCursor() = InvalidInputException("cursor", listOf("next from the last answer; list again without it"))
}

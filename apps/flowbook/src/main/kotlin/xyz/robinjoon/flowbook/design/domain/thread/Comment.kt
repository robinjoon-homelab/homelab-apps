package xyz.robinjoon.flowbook.design.domain.thread

import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.MAX_TEXT
import xyz.robinjoon.flowbook.design.domain.hasVisibleText
import java.time.Instant

/** 글쓴이. [key]가 같으면 같은 글쓴이다. [client]는 에이전트에게만 있다. */
data class Author(
    val key: String,
    val login: String,
    val client: String?,
) {
    val agent: Boolean get() = client != null
}

data class Comment(
    val id: CommentId,
    val author: Author,
    val body: String,
    val at: Instant,
    val editedAt: Instant? = null,
) {
    fun edited(
        body: String,
        at: Instant,
    ): Comment = copy(body = checked(body), editedAt = at)

    companion object {
        fun write(
            id: CommentId,
            author: Author,
            body: String,
            at: Instant,
        ): Comment = Comment(id, author, checked(body), at)

        // PostgreSQL은 글자 안의 NUL을 저장하지 못한다.
        private const val NUL = '\u0000'

        private fun checked(body: String): String =
            body.takeIf { it.hasVisibleText() && it.length <= MAX_TEXT && NUL !in it } ?: throw InvalidValueException("body")
    }
}

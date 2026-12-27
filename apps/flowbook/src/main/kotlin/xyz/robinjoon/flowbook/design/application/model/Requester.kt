package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.thread.Author
import java.util.UUID

/**
 * 흐름을 읽고 고치는 사람이나 에이전트. [commenter]는 댓글을 쓸 수 있는지, [editor]는 흐름까지 고칠 수 있는지다. [spaces]가
 * null이면 모든 스페이스를 다룬다. [connection]은 에이전트에게만 있다.
 */
data class Requester(
    val login: String,
    val client: String?,
    val commenter: Boolean,
    val editor: Boolean,
    val spaces: Set<SpaceId>?,
    val connection: UUID? = null,
) {
    /** 같으면 같은 요청자다. 에이전트는 연결마다 다르다. */
    val key: String get() = connection?.let { "agent:$it" } ?: "human:$login"

    val author: Author get() = Author(key, login, client)

    fun sees(space: SpaceId): Boolean = spaces == null || space in spaces
}

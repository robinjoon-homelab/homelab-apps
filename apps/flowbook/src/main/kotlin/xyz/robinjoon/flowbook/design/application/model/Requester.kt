package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.thread.Author

/**
 * 흐름을 읽고 고치는 사람이나 에이전트. [key]가 같으면 같은 요청자다. [commenter]는 댓글을 쓸 수 있는지, [editor]는
 * 흐름까지 고칠 수 있는지다. [spaces]가 null이면 모든 스페이스를 다룬다.
 */
data class Requester(
    val key: String,
    val login: String,
    val client: String?,
    val commenter: Boolean,
    val editor: Boolean,
    val spaces: Set<SpaceId>?,
) {
    val author: Author get() = Author(key, login, client)

    fun sees(space: SpaceId): Boolean = spaces == null || space in spaces
}

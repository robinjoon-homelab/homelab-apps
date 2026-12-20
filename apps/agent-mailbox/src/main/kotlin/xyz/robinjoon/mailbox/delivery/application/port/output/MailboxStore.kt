package xyz.robinjoon.mailbox.delivery.application.port.output

import xyz.robinjoon.mailbox.delivery.application.model.Post
import xyz.robinjoon.mailbox.delivery.application.model.Replay
import xyz.robinjoon.mailbox.delivery.application.model.Session
import java.util.UUID

interface MailboxStore {
    fun lock()

    fun post(id: UUID): Post?

    fun received(
        agent: String,
        id: UUID,
    ): Post?

    fun external(key: String): Post?

    fun recordExternal(key: String): Boolean

    fun thread(root: UUID): List<Post>

    fun channel(channel: String): List<Post>

    fun addressed(agent: String): List<Post>

    fun maintenance(now: Long): List<Post>

    fun since(time: Long): List<Post>

    fun queued(time: Long): Post?

    fun save(post: Post)

    fun replay(scope: String): Replay?

    fun remember(replay: Replay)

    fun fingerprint(value: Any): String

    fun sessions(): List<Session>

    fun register(sessions: List<Session>)

    fun remove(
        ids: List<UUID>,
        before: Long,
    )
}

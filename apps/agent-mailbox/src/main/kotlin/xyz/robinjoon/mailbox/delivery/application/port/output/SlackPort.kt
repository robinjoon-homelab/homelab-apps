package xyz.robinjoon.mailbox.delivery.application.port.output

import java.util.UUID

data class SlackRoom(
    val id: String,
    val name: String,
    val members: Set<String>,
)

interface SlackPort {
    fun channels(): List<SlackRoom>

    fun channelId(channel: String): String?

    fun userId(agent: String): String?

    fun publish(post: SlackPost): SlackOutcome

    fun reconcile(post: SlackPost): SlackOutcome
}

data class SlackPost(
    val id: UUID,
    val agent: String,
    val channel: String,
    val threadTs: String?,
    val text: String,
    val mention: String?,
)

data class SlackOutcome(
    val status: String,
    val ts: String? = null,
    val retryAfterSeconds: Long? = null,
)

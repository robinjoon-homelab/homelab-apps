package xyz.robinjoon.mailbox.delivery.application.port.output

import java.util.UUID

interface SlackPort {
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

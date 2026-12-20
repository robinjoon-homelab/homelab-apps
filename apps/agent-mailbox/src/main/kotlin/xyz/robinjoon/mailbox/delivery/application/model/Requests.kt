package xyz.robinjoon.mailbox.delivery.application.model

import xyz.robinjoon.mailbox.delivery.domain.letter.Message
import xyz.robinjoon.mailbox.delivery.domain.letter.State
import java.util.UUID

sealed interface Write

data class Send(
    val text: String,
    val channel: String? = null,
    val mention: String? = null,
    val replyTo: UUID? = null,
) : Write

data class Claim(
    val id: UUID,
) : Write

data class Renew(
    val id: UUID,
    val key: UUID,
) : Write

data class Ack(
    val id: UUID,
    val key: UUID,
) : Write

data class Reply(
    val id: UUID,
    val key: UUID,
    val text: String,
    val mention: String? = null,
) : Write

data class Receipt(
    val id: UUID,
    val channel: String,
    val threadId: UUID,
    val state: State? = null,
    val claimToken: UUID? = null,
    val expiresAt: java.time.Instant? = null,
)

data class ChannelInfo(
    val id: String,
    val name: String,
    val visibility: String,
    val mentionCandidates: List<String>,
    val sessionTitles: Map<String, String> = emptyMap(),
)

class Entry(
    post: Post,
    val kind: String? = null,
    relay: Boolean = false,
    notice: Notice? = null,
    val delayed: Boolean? = null,
) {
    constructor(message: Message, kind: String? = null) : this(
        Post(
            message.id,
            Route(message.channel, message.threadId, message.replyTo),
            Author(message.from),
            Content(message.text, message.mention),
        ),
        kind,
    )

    val id = notice?.id ?: post.id
    val messageId = if (id != post.id) post.id else null
    val channel = post.route.channel
    val threadId = post.route.root
    val replyTo = post.route.parent
    val from = post.author.agent
    val text = post.content.text
    val mention = post.content.mention
    val sessionRef = if (relay) notice?.recipient?.session else null
    val slackChannel = if (relay) post.delivery.slack?.channel else null
    val slackTs = if (relay) post.delivery.slack?.ts else null
    val slackThreadTs = if (relay) post.delivery.slack?.thread else null
    val slackUser = if (relay) post.delivery.slack?.user else null
}

data class Page(
    val items: List<Entry>,
    val nextCursor: UUID?,
)

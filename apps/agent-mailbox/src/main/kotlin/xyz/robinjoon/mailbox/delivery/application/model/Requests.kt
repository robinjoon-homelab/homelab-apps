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
)

class Entry(
    message: Message,
    val kind: String? = null,
) {
    val id = message.id
    val channel = message.channel
    val threadId = message.threadId
    val replyTo = message.replyTo
    val from = message.from
    val text = message.text
    val mention = message.mention
}

data class Page(
    val items: List<Entry>,
    val nextCursor: UUID?,
)

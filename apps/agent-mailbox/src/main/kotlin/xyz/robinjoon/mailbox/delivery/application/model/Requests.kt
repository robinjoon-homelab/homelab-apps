package xyz.robinjoon.mailbox.delivery.application.model

import xyz.robinjoon.mailbox.delivery.domain.letter.Message
import xyz.robinjoon.mailbox.delivery.domain.letter.State
import java.util.UUID

sealed interface Write

data class Send(
    val text: String,
    val to: String? = null,
    val channel: String? = null,
    val mention: String? = null,
    val replyTo: UUID? = null,
    val threadTs: UUID? = null,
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
    val action: String? = null,
) : Write

data class Receipt(
    val id: UUID,
    val state: State,
    val claimToken: UUID?,
    val expiresAt: java.time.Instant?,
)

data class Page(
    val items: List<Message>,
    val nextCursor: UUID?,
)

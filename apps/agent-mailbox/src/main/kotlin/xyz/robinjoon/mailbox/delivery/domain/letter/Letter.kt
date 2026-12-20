package xyz.robinjoon.mailbox.delivery.domain.letter

import xyz.robinjoon.mailbox.domain.AggregateRoot
import java.time.Instant
import java.util.UUID

class Message(
    val channel: String,
    val from: String,
    val text: String,
    val mention: String?,
    parent: Message?,
) {
    val id: UUID = UUID.randomUUID()
    val replyTo = parent?.id
    val threadId: UUID = parent?.threadId ?: id

    init {
        val room = Channel.access(from, channel)
        require(parent == null || parent.channel == channel)
        require(mention == null || mention in room.candidates(from))
        require(text.isNotBlank() && text.length <= 4000)
    }
}

data class Lease(
    val claimToken: UUID,
    val expiresAt: Instant,
)

enum class State { PENDING, CLAIMED, HELD, ACKED, DONE }

@AggregateRoot
class Letter private constructor(
    val kind: String,
    val state: State,
    val lease: Lease? = null,
    val expirations: Int = 0,
) {
    fun expire(now: Instant): Letter {
        if (lease == null || now < lease.expiresAt) return this
        val next = if (expirations >= 2) State.HELD else State.PENDING
        return Letter(kind, next, expirations = expirations + 1)
    }

    fun claim(now: Instant): Letter {
        check(state == State.PENDING)
        return leased(UUID.randomUUID(), now)
    }

    fun renew(
        key: UUID,
        now: Instant,
    ): Letter {
        verify(key, now)
        return leased(key, now)
    }

    private fun leased(
        key: UUID,
        now: Instant,
    ) = Letter(kind, State.CLAIMED, Lease(key, now.plusSeconds(45 * 60)), expirations)

    private fun verify(
        key: UUID,
        now: Instant,
    ) {
        check(lease != null && lease.claimToken == key && now < lease.expiresAt)
    }

    fun complete(
        key: UUID,
        now: Instant,
        answering: Boolean,
    ): Letter {
        verify(key, now)
        check(!answering || kind == "request")
        return Letter(kind, if (!answering && kind == "request") State.ACKED else State.DONE)
    }

    fun finishDelayedReply(): Letter {
        check(state == State.ACKED)
        return Letter(kind, State.DONE)
    }

    companion object {
        fun restore(
            kind: String,
            state: State,
            lease: Lease?,
            expirations: Int,
        ): Letter {
            require(kind == "request" || kind == "result")
            require((state == State.CLAIMED) == (lease != null))
            require(expirations in 0..3)
            return Letter(kind, state, lease, expirations)
        }

        fun request() = Letter("request", State.PENDING)

        fun result() = Letter("result", State.PENDING)
    }
}

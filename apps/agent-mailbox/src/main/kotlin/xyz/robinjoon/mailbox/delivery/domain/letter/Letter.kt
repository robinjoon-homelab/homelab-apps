package xyz.robinjoon.mailbox.delivery.domain.letter

import xyz.robinjoon.mailbox.domain.AggregateRoot
import java.time.Instant
import java.util.UUID

const val MAC = "mac/inbox"
const val CHANNEL = "sandbox"
val agents = listOf("dot", "muse", "pickle", MAC)

data class Slack(
    val channel: String,
    val ts: UUID,
    val threadTs: UUID,
    val action: String? = null,
)

data class Message(
    val id: UUID,
    val from: String,
    val to: String?,
    val text: String,
    val replyTo: UUID? = null,
    val slack: Slack? = null,
) {
    init {
        require(from in agents && (to == null || to in agents))
        require(text.isNotBlank() && text.length <= 4000)
        if (slack == null) {
            require(to != null)
        } else {
            require(from != to && from != MAC && to != MAC && slack.channel == CHANNEL)
        }
    }
}

data class Lease(
    val claimToken: UUID,
    val expiresAt: Instant,
)

enum class State { PENDING, CLAIMED, HELD, WAITING, DONE }

@AggregateRoot
class Letter private constructor(
    val message: Message,
    val state: State,
    val lease: Lease? = null,
    private val expirations: Int = 0,
) {
    fun expire(now: Instant): Letter {
        if (lease == null || now < lease.expiresAt) return this
        val next = if (expirations >= 2) State.HELD else State.PENDING
        return Letter(message, next, expirations = expirations + 1)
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
    ) = Letter(message, State.CLAIMED, Lease(key, now.plusSeconds(45 * 60)), expirations)

    private fun verify(
        key: UUID,
        now: Instant,
    ) {
        check(lease != null && lease.claimToken == key && now < lease.expiresAt)
    }

    fun acknowledge(
        key: UUID,
        now: Instant,
    ): Letter {
        verify(key, now)
        val waiting = message.to == MAC && message.replyTo == null
        return Letter(message, if (waiting) State.WAITING else State.DONE)
    }

    fun complete(
        key: UUID?,
        now: Instant,
    ): Letter {
        if (key == null) {
            check(state == State.WAITING)
        } else {
            verify(key, now)
            check(message.slack != null || message.replyTo == null)
        }
        return Letter(message, State.DONE)
    }

    companion object {
        fun deliver(message: Message) = Letter(message, if (message.to == null) State.DONE else State.PENDING)
    }
}

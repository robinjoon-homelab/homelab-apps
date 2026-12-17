package xyz.robinjoon.mailbox.delivery.application.service

import xyz.robinjoon.mailbox.delivery.application.model.Ack
import xyz.robinjoon.mailbox.delivery.application.model.Claim
import xyz.robinjoon.mailbox.delivery.application.model.Page
import xyz.robinjoon.mailbox.delivery.application.model.Receipt
import xyz.robinjoon.mailbox.delivery.application.model.Renew
import xyz.robinjoon.mailbox.delivery.application.model.Reply
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.model.Write
import xyz.robinjoon.mailbox.delivery.application.port.input.MailboxUseCase
import xyz.robinjoon.mailbox.delivery.domain.letter.CHANNEL
import xyz.robinjoon.mailbox.delivery.domain.letter.Letter
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import xyz.robinjoon.mailbox.delivery.domain.letter.Message
import xyz.robinjoon.mailbox.delivery.domain.letter.Slack
import xyz.robinjoon.mailbox.delivery.domain.letter.State
import xyz.robinjoon.mailbox.delivery.domain.letter.agents
import java.time.Clock
import java.time.Instant
import java.util.UUID

class MailboxService(
    private val clock: Clock,
) : MailboxUseCase {
    private val letters = linkedMapOf<UUID, Letter>()
    private val retries = mutableMapOf<Pair<String, String>, Pair<Write, Receipt>>()

    private var resetAt = clock.instant().plusSeconds(86400)

    private fun resetIfDue(): Instant {
        val now = clock.instant()
        if (now >= resetAt) {
            letters.clear()
            retries.clear()
            resetAt = now.plusSeconds(86400)
        }
        return now
    }

    // One monitor covers allocation, the original letter and the replay receipt.
    @Synchronized
    override fun write(
        agent: String,
        key: String?,
        command: Write,
    ): Receipt {
        require(agent in agents)
        val now = resetIfDue()
        if (key != null) {
            require(key.isNotBlank() && key.length <= 128)
            val previous = retries[agent to key]
            if (previous != null) {
                check(previous.first == command)
                return previous.second
            }
            check(retries.size < 8192)
        }
        val result =
            when (command) {
                is Send -> send(agent, command, now)
                is Claim -> owned(agent, command.id).expire(now).claim(now)
                is Renew -> owned(agent, command.id).renew(command.key, now)
                is Ack -> owned(agent, command.id).acknowledge(command.key, now)
                is Reply -> reply(agent, command, now)
            }
        letters[result.message.id] = result
        val receipt = Receipt(result.message.id, result.state, result.lease?.claimToken, result.lease?.expiresAt)
        if (key != null) retries[agent to key] = command to receipt
        return receipt
    }

    private fun owned(
        agent: String,
        id: UUID,
    ) = letters[id]?.takeIf { it.message.to == agent } ?: throw NoSuchElementException()

    private fun send(
        agent: String,
        request: Send,
        now: Instant,
    ): Letter {
        if (request.channel != null) {
            require(request.to == null && request.replyTo == null)
            require(agent != MAC && request.channel == CHANNEL)
            request.threadTs?.let { root(it) }
            val id = UUID.randomUUID()
            val slack = Slack(request.channel, id, request.threadTs ?: id)
            return allocate(Message(id, agent, request.mention, request.text, slack = slack))
        }
        require(request.mention == null && request.threadTs == null)
        if (request.replyTo == null) return allocate(Message(UUID.randomUUID(), agent, request.to, request.text))
        require(agent == MAC && request.to == null)
        val done = owned(agent, request.replyTo).complete(null, now)
        return respond(done, request.text, done.message.from, null)
    }

    private fun reply(
        agent: String,
        request: Reply,
        now: Instant,
    ): Letter {
        val done = owned(agent, request.id).complete(request.key, now)
        val source = done.message
        if (source.slack == null) {
            require(request.mention == null && request.action == null)
            return respond(done, request.text, source.from, null)
        }
        val action = request.action ?: if (source.slack.action == "handoff") "return" else "final"
        require((action == "handoff") == (request.mention != null))
        val recipient =
            when (action) {
                "handoff" -> request.mention
                "return" -> source.from
                "final" -> null
                else -> throw IllegalArgumentException()
            }
        return respond(done, request.text, recipient, source.slack.copy(ts = UUID.randomUUID(), action = action))
    }

    private fun respond(
        done: Letter,
        text: String,
        recipient: String?,
        slack: Slack?,
    ): Letter {
        val original = done.message
        val response = Message(slack?.ts ?: UUID.randomUUID(), requireNotNull(original.to), recipient, text, original.id, slack)
        val next = allocate(response)
        letters[original.id] = done
        return next
    }

    private fun allocate(message: Message): Letter {
        check(letters.size < 1024)
        return Letter.deliver(message)
    }

    @Synchronized
    override fun inbox(
        agent: String,
        cursor: UUID?,
    ): Page {
        require(agent in agents)
        val now = resetIfDue()
        return page(cursor) { it.message.to == agent && it.expire(now).state == State.PENDING }
    }

    private fun root(id: UUID) {
        if (letters[id]?.message?.slack?.threadTs != id) throw NoSuchElementException()
    }

    @Synchronized
    override fun history(
        agent: String,
        channel: String,
        thread: UUID?,
        cursor: UUID?,
    ): Page {
        require(agent in agents && agent != MAC)
        resetIfDue()
        if (channel != CHANNEL) throw NoSuchElementException()
        if (thread != null) root(thread)
        return page(cursor) { letter ->
            val slack = letter.message.slack
            slack != null && slack.threadTs == (thread ?: slack.ts)
        }
    }

    private fun page(
        cursor: UUID?,
        matches: (Letter) -> Boolean,
    ): Page {
        require(cursor == null || cursor in letters)
        val start = if (cursor == null) 0 else letters.keys.indexOf(cursor) + 1
        val items =
            letters.values
                .asSequence()
                .drop(start)
                .filter(matches)
                .take(101)
                .map { it.message }
                .toList()
        return Page(items.take(100), if (items.size > 100) items[99].id else null)
    }
}

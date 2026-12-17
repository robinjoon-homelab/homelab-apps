package xyz.robinjoon.mailbox.delivery.application.service

import xyz.robinjoon.mailbox.delivery.application.model.Ack
import xyz.robinjoon.mailbox.delivery.application.model.ChannelInfo
import xyz.robinjoon.mailbox.delivery.application.model.Claim
import xyz.robinjoon.mailbox.delivery.application.model.Entry
import xyz.robinjoon.mailbox.delivery.application.model.Page
import xyz.robinjoon.mailbox.delivery.application.model.Receipt
import xyz.robinjoon.mailbox.delivery.application.model.Renew
import xyz.robinjoon.mailbox.delivery.application.model.Reply
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.model.Write
import xyz.robinjoon.mailbox.delivery.application.port.input.MailboxUseCase
import xyz.robinjoon.mailbox.delivery.domain.letter.Channel
import xyz.robinjoon.mailbox.delivery.domain.letter.Letter
import xyz.robinjoon.mailbox.delivery.domain.letter.Message
import xyz.robinjoon.mailbox.delivery.domain.letter.State
import xyz.robinjoon.mailbox.delivery.domain.letter.agents
import java.time.Clock
import java.time.Instant
import java.util.UUID

class MailboxService(
    private val clock: Clock,
) : MailboxUseCase {
    private val messages = linkedMapOf<UUID, Message>()
    private val letters = mutableMapOf<Pair<String, UUID>, Letter>()
    private val retries = mutableMapOf<Pair<String, String>, Pair<Write, Receipt>>()

    private var resetAt = clock.instant().plusSeconds(86400)

    private fun resetIfDue(): Instant {
        val now = clock.instant()
        if (now >= resetAt) {
            messages.clear()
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
        val receipt =
            when (command) {
                is Send -> send(agent, command)
                is Claim -> update(agent, command.id) { it.expire(now).claim(now) }
                is Renew -> update(agent, command.id) { it.renew(command.key, now) }
                is Ack -> update(agent, command.id) { it.complete(command.key, now, answering = false) }
                is Reply -> reply(agent, command, now)
            }
        if (key != null) retries[agent to key] = command to receipt
        return receipt
    }

    private fun owned(
        agent: String,
        id: UUID,
    ) = letters[agent to id] ?: throw NoSuchElementException()

    private fun update(
        agent: String,
        id: UUID,
        change: (Letter) -> Letter,
    ): Receipt {
        val next = change(owned(agent, id))
        val message = messages.getValue(id)
        letters[agent to id] = next
        return Receipt(id, message.channel, message.threadId, next.state, next.lease?.claimToken, next.lease?.expiresAt)
    }

    private fun visible(
        agent: String,
        id: UUID,
    ): Message {
        val message = messages[id] ?: throw NoSuchElementException()
        Channel.access(agent, message.channel)
        return message
    }

    private fun send(
        agent: String,
        request: Send,
    ): Receipt {
        require((request.channel == null) != (request.replyTo == null))
        val parent = request.replyTo?.let { visible(agent, it) }
        val channel = parent?.channel ?: requireNotNull(request.channel)
        val message = Message(channel, agent, request.text, request.mention, parent)
        if (parent == null || Channel.access(agent, channel).visibility != "direct") return publish(message)
        val previous = letters[agent to parent.id]
        if (previous?.state != State.ACKED) return publish(message)
        val done = previous.finishDelayedReply()
        val receipt = publish(message, parent.from)
        letters[agent to parent.id] = done
        return receipt
    }

    private fun reply(
        agent: String,
        request: Reply,
        now: Instant,
    ): Receipt {
        val done = owned(agent, request.id).complete(request.key, now, answering = true)
        val original = visible(agent, request.id)
        val answer = Message(original.channel, agent, request.text, request.mention, original)
        val receipt = publish(answer, original.from)
        letters[agent to request.id] = done
        return receipt
    }

    private fun publish(
        message: Message,
        resultFor: String? = null,
    ): Receipt {
        check(messages.size < 1024)
        val target = message.mention
        if (target != null) {
            check(messages.values.count { it.threadId == message.threadId && it.mention != null } < 4)
        }
        // One post may create two independently claimable notifications.
        messages[message.id] = message
        if (target != null) letters[target to message.id] = Letter.request()
        if (resultFor != null && resultFor != target) letters[resultFor to message.id] = Letter.result()
        return Receipt(message.id, message.channel, message.threadId)
    }

    @Synchronized
    override fun channels(agent: String): List<ChannelInfo> {
        resetIfDue()
        return Channel.available(agent).map { ChannelInfo(it.id, it.name, it.visibility, it.candidates(agent)) }
    }

    @Synchronized
    override fun inbox(
        agent: String,
        cursor: UUID?,
    ): Page {
        require(agent in agents)
        val now = resetIfDue()
        val source = messages.values.asSequence().filter { agent to it.id in letters }
        return page(source, cursor) { message ->
            val letter = owned(agent, message.id).expire(now)
            if (letter.state == State.PENDING) Entry(message, letter.kind) else null
        }
    }

    @Synchronized
    override fun history(
        agent: String,
        channel: String,
        cursor: UUID?,
    ): Page {
        resetIfDue()
        Channel.access(agent, channel)
        val roots = messages.values.asSequence().filter { it.channel == channel && it.replyTo == null }
        return page(roots, cursor) { Entry(it) }
    }

    @Synchronized
    override fun thread(
        agent: String,
        id: UUID,
        cursor: UUID?,
    ): Page {
        resetIfDue()
        val root = visible(agent, id).threadId
        return page(messages.values.asSequence().filter { it.threadId == root }, cursor) { Entry(it) }
    }

    private fun page(
        source: Sequence<Message>,
        cursor: UUID?,
        entry: (Message) -> Entry?,
    ): Page {
        val start = if (cursor == null) 0 else source.indexOfFirst { it.id == cursor } + 1
        require(cursor == null || start > 0)
        val items =
            source
                .drop(start)
                .mapNotNull(entry)
                .take(101)
                .toList()
        return Page(items.take(100), if (items.size > 100) items[99].id else null)
    }
}

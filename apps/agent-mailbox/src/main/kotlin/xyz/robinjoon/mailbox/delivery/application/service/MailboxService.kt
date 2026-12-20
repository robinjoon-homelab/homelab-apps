package xyz.robinjoon.mailbox.delivery.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.mailbox.delivery.application.model.Ack
import xyz.robinjoon.mailbox.delivery.application.model.Author
import xyz.robinjoon.mailbox.delivery.application.model.Claim
import xyz.robinjoon.mailbox.delivery.application.model.Delivered
import xyz.robinjoon.mailbox.delivery.application.model.Entry
import xyz.robinjoon.mailbox.delivery.application.model.Finalize
import xyz.robinjoon.mailbox.delivery.application.model.Notice
import xyz.robinjoon.mailbox.delivery.application.model.Page
import xyz.robinjoon.mailbox.delivery.application.model.Post
import xyz.robinjoon.mailbox.delivery.application.model.Publication
import xyz.robinjoon.mailbox.delivery.application.model.Published
import xyz.robinjoon.mailbox.delivery.application.model.Receipt
import xyz.robinjoon.mailbox.delivery.application.model.Register
import xyz.robinjoon.mailbox.delivery.application.model.RelayWrite
import xyz.robinjoon.mailbox.delivery.application.model.Renew
import xyz.robinjoon.mailbox.delivery.application.model.Replay
import xyz.robinjoon.mailbox.delivery.application.model.Reply
import xyz.robinjoon.mailbox.delivery.application.model.Reservation
import xyz.robinjoon.mailbox.delivery.application.model.Reserve
import xyz.robinjoon.mailbox.delivery.application.model.SavedResponse
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.model.Write
import xyz.robinjoon.mailbox.delivery.application.port.input.MailboxUseCase
import xyz.robinjoon.mailbox.delivery.application.port.input.RelayUseCase
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackInbox
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackIncoming
import xyz.robinjoon.mailbox.delivery.application.port.output.MailboxStore
import xyz.robinjoon.mailbox.delivery.domain.letter.DirectChannel
import xyz.robinjoon.mailbox.delivery.domain.letter.Letter
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import xyz.robinjoon.mailbox.delivery.domain.letter.State
import xyz.robinjoon.mailbox.delivery.domain.letter.agents
import java.time.Clock
import java.util.UUID

@Transactional
class MailboxService(
    private val store: MailboxStore,
    private val rooms: MailboxChannels,
    private val delivery: MessageDelivery,
    private val clock: Clock,
) : MailboxUseCase,
    RelayUseCase,
    SlackInbox {
    override fun receive(event: SlackIncoming): Boolean {
        store.lock()
        return delivery.receive(event)
    }

    private fun once(
        agent: String,
        key: String,
        command: Any,
        execute: () -> SavedResponse,
    ): SavedResponse {
        require(agent in agents && key.isNotBlank() && key.length <= 128)
        val scope = store.fingerprint("$agent:$key")
        val hash = store.fingerprint(command)
        store.lock()
        val replay = store.replay(scope)
        if (replay != null) {
            check(hash == replay.fingerprint)
            val reservation = replay.response.reservation
            if (reservation?.text != null) {
                val post = checkNotNull(store.post(checkNotNull(reservation.id)))
                check(rooms.readable(agent, post))
            }
            val receipt = replay.response.receipt
            if (receipt != null) verifyReplay(agent, command, receipt)
            return replay.response
        }
        val response = execute()
        store.remember(Replay(scope, hash, response, clock.millis()))
        return response
    }

    private fun verifyReplay(
        agent: String,
        command: Any,
        receipt: Receipt,
    ) {
        if (command is Send || command is Reply) {
            val post = store.post(receipt.id) ?: throw NoSuchElementException()
            if (!rooms.readable(agent, post)) throw NoSuchElementException()
        } else {
            owned(agent, receipt.id)
        }
    }

    override fun write(
        agent: String,
        key: String,
        command: Write,
    ): Receipt {
        val saved =
            once(agent, key, command) {
                val receipt =
                    when (command) {
                        is Send -> send(agent, command)
                        is Claim -> update(agent, command.id) { it.expire(clock.instant()).claim(clock.instant()) }
                        is Renew -> update(agent, command.id) { it.renew(command.key, clock.instant()) }
                        is Ack -> acknowledge(agent, command)
                        is Reply -> reply(agent, command)
                    }
                SavedResponse(receipt)
            }
        return checkNotNull(saved.receipt)
    }

    private fun send(
        agent: String,
        command: Send,
    ): Receipt {
        require((command.channel == null) != (command.replyTo == null))
        val parent = command.replyTo?.let { delivery.visible(agent, it) }
        require(agent != MAC)
        val delayed = parent?.delivery?.notices?.firstOrNull { it.recipient.agent == agent && it.progress.state == State.ACKED }
        val answering = delayed != null && DirectChannel.exists(parent.route.channel)
        require(answering || agent in rooms.settings.senders)
        val post = delivery.post(Author(agent), command, parent, answering)
        if (answering) {
            store.save(parent.replace(delayed.update(delayed.letter().finishDelayedReply(), clock.millis())))
        }
        return post.receipt()
    }

    private fun owned(
        agent: String,
        id: UUID,
    ): Pair<Post, Notice> {
        val post = store.received(agent, id) ?: throw NoSuchElementException()
        val item = post.delivery.notices.single { it.recipient.agent == agent && it.id == id }
        if (!rooms.readable(agent, post)) throw NoSuchElementException()
        return post to item
    }

    private fun update(
        agent: String,
        id: UUID,
        change: (Letter) -> Letter,
    ): Receipt {
        val (post, notice) = owned(agent, id)
        val next = change(notice.letter())
        store.save(post.replace(notice.update(next, clock.millis())))
        return Receipt(id, post.route.channel, post.route.root, next.state, next.lease?.claimToken, next.lease?.expiresAt)
    }

    private fun acknowledge(
        agent: String,
        command: Ack,
    ): Receipt {
        if (agent == MAC) {
            require(owned(agent, command.id).second.kind == "result")
        }
        return update(agent, command.id) { it.complete(command.key, clock.instant(), false) }
    }

    private fun reply(
        agent: String,
        command: Reply,
    ): Receipt {
        val (post, notice) = owned(agent, command.id)
        require(agent != MAC)
        val done = notice.letter().complete(command.key, clock.instant(), true)
        require(!command.text.contains(command.key.toString(), ignoreCase = true))
        val answer = delivery.post(Author(agent), Send(command.text, mention = command.mention), post, true)
        store.save(post.replace(notice.update(done, clock.millis())))
        return answer.receipt()
    }

    private fun Post.receipt() = Receipt(id, route.channel, route.root)

    override fun relay(
        key: String,
        command: RelayWrite,
    ): Reservation {
        val saved =
            once(MAC, key, command) {
                val response =
                    when (command) {
                        is Register -> {
                            rooms.register(command.sessions)
                            Reservation(status = "registered")
                        }

                        is Reserve -> {
                            reserve(command)
                        }

                        is Delivered -> {
                            delivered(command)
                        }

                        is Finalize -> {
                            finish(command)
                        }

                        is Published -> {
                            publish(command)
                        }
                    }
                SavedResponse(reservation = response)
            }
        return checkNotNull(saved.reservation)
    }

    private fun reserve(command: Reserve): Reservation {
        require(rooms.enabled(command.sessionRef, command.channel))
        require(command.mention == null || (command.mention in agents && command.mention != MAC))
        val send = Send(command.text, command.channel, command.mention)
        return delivery.post(Author(MAC, command.sessionRef), send, null, false).reservation()
    }

    private fun Post.reservation(): Reservation {
        val slack = delivery.slack
        val body = if (slack == null) content.text else rooms.relayText(this)
        return Reservation(id, route.channel, body, slack?.channel, slack?.thread, delivery.status.name)
    }

    private fun delivered(command: Delivered): Reservation {
        val (post, item) = owned(MAC, command.id)
        require(item.recipient.session != null && rooms.enabled(item.recipient.session, post.route.channel))
        require(command.receipt.isNotBlank() && command.receipt.length <= 256)
        check(item.kind == "request")
        val ack = item.letter().complete(command.claimToken, clock.instant(), false)
        store.save(post.replace(item.update(ack, clock.millis(), command.receipt)))
        return Reservation(post.id, post.route.channel, status = "waiting")
    }

    private fun finish(command: Finalize): Reservation {
        val (post, item) = owned(MAC, command.id)
        require(item.recipient.session == command.sessionRef && item.progress.receipt != null)
        val done = item.letter().finishDelayedReply()
        val answer = delivery.post(item.recipient, Send(command.text), post, true)
        store.save(post.replace(item.update(done, clock.millis(), item.progress.receipt)))
        return answer.reservation()
    }

    private fun publish(command: Published): Reservation {
        val post = store.post(command.id) ?: throw NoSuchElementException()
        require(post.author.agent == MAC && post.author.session != null)
        require(post.delivery.slack?.channel == command.slackChannel && rooms.readable(MAC, post))
        check(post.delivery.status == Publication.RELAY)
        delivery.confirm(post, command.slackTs)
        return Reservation(post.id, post.route.channel, status = "published")
    }

    @Transactional(readOnly = true)
    override fun channels(agent: String) = rooms.list(agent)

    @Transactional(readOnly = true)
    override fun inbox(
        agent: String,
        cursor: UUID?,
    ) = items(agent, cursor, false)

    @Transactional(readOnly = true)
    override fun pending(cursor: UUID?) = items(MAC, cursor, true)

    private fun items(
        agent: String,
        cursor: UUID?,
        pending: Boolean,
    ): Page {
        require(agent in agents)
        val source =
            store.addressed(agent).asSequence().filter { rooms.readable(agent, it) }.flatMap { post ->
                post.delivery.notices
                    .filter { it.recipient.agent == agent }
                    .map { post to it }
            }
        val start = if (cursor == null) 0 else source.indexOfFirst { it.second.id == cursor } + 1
        require(cursor == null || start > 0)
        val now = clock.instant()
        val rows =
            source
                .drop(start)
                .filter { (_, item) ->
                    if (pending) {
                        item.progress.receipt != null && item.progress.state == State.ACKED
                    } else {
                        item.letter().expire(now).state == State.PENDING
                    }
                }.take(101)
                .map { (post, item) ->
                    val late = agent == MAC && post.delivery.slack != null && !pending && now.toEpochMilli() >= item.changed + 60000
                    Entry(post, item.kind, agent == MAC, item, late)
                }.toList()
        return page(rows)
    }

    @Transactional(readOnly = true)
    override fun history(
        agent: String,
        channel: String,
        cursor: UUID?,
    ): Page {
        rooms.authorize(agent, channel)
        return read(agent, store.channel(channel).filter { it.route.parent == null }, cursor)
    }

    @Transactional(readOnly = true)
    override fun thread(
        agent: String,
        id: UUID,
        cursor: UUID?,
    ): Page {
        val original = delivery.visible(agent, id)
        val thread = store.thread(original.route.root).filter { it.route.channel == original.route.channel }
        return read(agent, thread, cursor)
    }

    private fun read(
        agent: String,
        posts: List<Post>,
        cursor: UUID?,
    ): Page {
        val visible = posts.filter { it.published() && rooms.readable(agent, it) }
        val start = if (cursor == null) 0 else visible.indexOfFirst { it.id == cursor } + 1
        require(cursor == null || start > 0)
        return page(
            visible
                .asSequence()
                .drop(start)
                .take(101)
                .map { Entry(it) }
                .toList(),
        )
    }

    private fun page(rows: List<Entry>) = Page(rows.take(100), if (rows.size > 100) rows[99].id else null)
}

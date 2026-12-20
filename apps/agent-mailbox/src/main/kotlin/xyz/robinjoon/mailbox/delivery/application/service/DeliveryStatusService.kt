package xyz.robinjoon.mailbox.delivery.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.mailbox.delivery.application.model.DeliveryStatus
import xyz.robinjoon.mailbox.delivery.application.model.Notice
import xyz.robinjoon.mailbox.delivery.application.model.RecipientStatus
import xyz.robinjoon.mailbox.delivery.application.model.Warning
import xyz.robinjoon.mailbox.delivery.application.port.input.DeliveryStatusUseCase
import xyz.robinjoon.mailbox.delivery.application.port.output.MailboxStore
import xyz.robinjoon.mailbox.delivery.domain.letter.State
import java.time.Clock
import java.util.UUID

@Transactional(readOnly = true)
class DeliveryStatusService(
    private val store: MailboxStore,
    private val rooms: MailboxChannels,
    private val clock: Clock,
) : DeliveryStatusUseCase {
    override fun status(
        agent: String,
        id: UUID,
    ): DeliveryStatus {
        val post = store.post(id) ?: throw NoSuchElementException()
        rooms.authorize(agent, post.route.channel)
        if (post.author.agent != agent || !rooms.matchesLocation(post)) throw NoSuchElementException()
        if (post.route.channel.endsWith("-mac") && !rooms.current(post)) throw NoSuchElementException()
        return DeliveryStatus(id, post.delivery.status, post.delivery.notices.map(::recipient))
    }

    private fun recipient(item: Notice): RecipientStatus {
        val state = item.letter().expire(clock.instant()).state
        val waiting = state == State.ACKED && item.progress.receipt != null
        val name = if (waiting) "WAITING" else state.name
        return RecipientStatus(item.recipient.agent, item.kind, name, item.warning != Warning.NONE && state == State.PENDING)
    }
}

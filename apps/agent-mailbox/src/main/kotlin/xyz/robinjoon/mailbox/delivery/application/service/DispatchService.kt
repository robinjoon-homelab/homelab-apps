package xyz.robinjoon.mailbox.delivery.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.mailbox.delivery.application.model.Dispatch
import xyz.robinjoon.mailbox.delivery.application.model.Notice
import xyz.robinjoon.mailbox.delivery.application.model.Outcome
import xyz.robinjoon.mailbox.delivery.application.model.Post
import xyz.robinjoon.mailbox.delivery.application.model.Publication
import xyz.robinjoon.mailbox.delivery.application.model.Warning
import xyz.robinjoon.mailbox.delivery.application.port.input.DispatchUseCase
import xyz.robinjoon.mailbox.delivery.application.port.output.MailboxStore
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import xyz.robinjoon.mailbox.delivery.domain.letter.State
import java.time.Clock
import java.util.UUID

@Transactional
class DispatchService(
    private val store: MailboxStore,
    private val rooms: MailboxChannels,
    private val delivery: MessageDelivery,
    private val clock: Clock,
) : DispatchUseCase {
    override fun take(): Dispatch? {
        store.lock()
        val now = clock.millis()
        val post = store.queued(now) ?: return null
        // 채널 목록이 갱신될 때까지 기존 발송과 대조 작업을 구분해 유지한다.
        if (!rooms.availableForDispatch(post)) {
            store.save(post.copy(delivery = post.delivery.copy(due = now + 30000)))
            return null
        }
        if (!rooms.current(post)) {
            store.save(post.copy(delivery = post.delivery.copy(status = Publication.HELD, due = null)))
            return null
        }
        // 커밋 직후 프로세스가 종료돼도 다음 실행은 게시 여부부터 확인한다.
        val reserved = post.delivery.copy(status = Publication.UNKNOWN, due = now + 120000, attempt = UUID.randomUUID())
        val next = post.copy(delivery = reserved)
        store.save(next)
        return Dispatch(next, post.delivery.status == Publication.UNKNOWN, delivery.wake(post))
    }

    override fun settle(
        dispatch: Dispatch,
        outcome: Outcome,
    ) {
        store.lock()
        val post = store.post(dispatch.post.id) ?: return
        if (post.delivery.attempt != dispatch.post.delivery.attempt || post.delivery.status != Publication.UNKNOWN) return
        if (outcome.status == "SENT") {
            delivery.confirm(post, checkNotNull(outcome.ts))
            return
        }
        val status = nextStatus(dispatch, outcome.status)
        val wait = (outcome.retryAfterSeconds ?: 30L).coerceIn(1L, 86400L)
        val due = if (status == Publication.HELD) null else clock.millis() + wait * 1000
        store.save(post.copy(delivery = post.delivery.copy(status = status, due = due, attempt = null)))
    }

    private fun nextStatus(
        dispatch: Dispatch,
        outcome: String,
    ): Publication {
        val retry = if (dispatch.reconcile) Publication.UNKNOWN else Publication.QUEUED
        return when (outcome) {
            "RETRY" -> retry
            "UNKNOWN" -> Publication.UNKNOWN
            "HELD" -> if (rooms.availableForDispatch(dispatch.post)) Publication.HELD else retry
            else -> Publication.HELD
        }
    }

    override fun maintain(): List<String> {
        store.lock()
        val now = clock.millis()
        val alerts = mutableListOf<String>()
        val expired = mutableListOf<UUID>()
        val posts = store.maintenance(now)
        for (post in posts) {
            if (now >= post.expiry()) {
                expired.add(post.id)
                continue
            }
            val notices =
                post.delivery.notices.map { notice ->
                    val warning = warning(post, notice, now)
                    if (warning != notice.warning) alerts.add("${notice.recipient.agent} ${notice.id} $warning")
                    notice.copy(warning = warning)
                }
            if (notices != post.delivery.notices) store.save(post.copy(delivery = post.delivery.copy(notices = notices)))
        }
        store.remove(expired, now - 30L * 86400000)
        return alerts
    }

    private fun warning(
        post: Post,
        item: Notice,
        now: Long,
    ): Warning {
        if (item.progress.state != State.DONE && now - post.created >= 29L * 86400000) return Warning.EXPIRY
        if (item.warning == Warning.NONE && shouldWarn(item, now)) return Warning.DELAY
        return item.warning
    }

    private fun shouldWarn(
        notice: Notice,
        now: Long,
    ): Boolean {
        if (notice.kind != "request") return false
        val state = notice.letter().expire(clock.instant()).state
        val delay = if (notice.recipient.agent == MAC && notice.recipient.session != null) 60000 else 1800000
        return state == State.HELD || (state == State.PENDING && now >= notice.changed + delay)
    }
}

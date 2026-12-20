package xyz.robinjoon.mailbox.delivery.application.model

import xyz.robinjoon.mailbox.delivery.domain.letter.Lease
import xyz.robinjoon.mailbox.delivery.domain.letter.Letter
import xyz.robinjoon.mailbox.delivery.domain.letter.State
import java.util.UUID

data class Route(
    val channel: String,
    val root: UUID,
    val parent: UUID? = null,
    val request: UUID = root,
    val directSession: String? = null,
)

data class Author(
    val agent: String,
    val session: String? = null,
)

data class Content(
    val text: String,
    val mention: String? = null,
    val resultFor: Author? = null,
)

data class SlackLocation(
    val team: String,
    val channel: String,
    val user: String,
    val thread: String? = null,
    val ts: String? = null,
)

enum class Publication { LOCAL, QUEUED, UNKNOWN, HELD, RELAY, SENT }

data class Delivery(
    val status: Publication = Publication.LOCAL,
    val slack: SlackLocation? = null,
    val due: Long? = null,
    val notices: List<Notice> = emptyList(),
    val attempt: UUID? = null,
    val posted: Long? = null,
)

data class Progress(
    val state: State = State.PENDING,
    val lease: Lease? = null,
    val expirations: Int = 0,
    val receipt: String? = null,
)

enum class Warning { NONE, DELAY, EXPIRY }

data class Notice(
    val id: UUID,
    val recipient: Author,
    val kind: String,
    val progress: Progress = Progress(),
    val changed: Long,
    val warning: Warning = Warning.NONE,
) {
    fun nextWarning(created: Long): Long? {
        if (progress.state == State.DONE) return null
        val expiry = if (warning == Warning.EXPIRY) null else created + 29L * 86400000
        if (warning != Warning.NONE || kind != "request" || progress.state == State.ACKED) return expiry
        val timeout = progress.lease?.expiresAt?.toEpochMilli()
        val delay = if (recipient.session != null) 60000 else 1800000
        return minOf(timeout ?: (changed + delay), expiry ?: Long.MAX_VALUE)
    }

    fun letter() = Letter.restore(kind, progress.state, progress.lease, progress.expirations)

    fun update(
        letter: Letter,
        now: Long,
        receipt: String? = null,
    ) = copy(progress = Progress(letter.state, letter.lease, letter.expirations, receipt), changed = now)
}

data class Post(
    val id: UUID,
    val route: Route,
    val author: Author,
    val content: Content,
    val delivery: Delivery = Delivery(),
    val created: Long = 0,
) {
    fun replace(notice: Notice): Post {
        val updated =
            delivery.notices.map {
                if (it.id == notice.id && it.recipient == notice.recipient) notice else it
            }
        return copy(delivery = delivery.copy(notices = updated))
    }

    fun expiry(): Long {
        val notices = delivery.notices
        val completed =
            published() &&
                notices.all {
                    it.progress.state == State.DONE ||
                        (it.progress.state == State.ACKED && it.progress.receipt == null)
                }
        return if (completed) (notices.maxOfOrNull { it.changed } ?: created) + 7L * 86400000 else created + 30L * 86400000
    }

    fun nextMaintenance(): Long {
        val expiry = expiry()
        val notices = delivery.notices
        val warning = notices.mapNotNull { it.nextWarning(created) }.minOrNull()
        return minOf(expiry, warning ?: expiry)
    }

    fun published() = delivery.status == Publication.LOCAL || delivery.status == Publication.SENT
}

data class Session(
    val ref: String,
    val title: String,
    val channels: List<String>,
    val bindings: Map<String, String> = emptyMap(),
)

sealed interface RelayWrite

data class Register(
    val sessions: List<Session>,
) : RelayWrite

data class Reserve(
    val sessionRef: String,
    val channel: String,
    val text: String,
    val mention: String? = null,
) : RelayWrite

data class Delivered(
    val id: UUID,
    val claimToken: UUID,
    val receipt: String,
) : RelayWrite

data class Finalize(
    val id: UUID,
    val sessionRef: String,
    val text: String,
) : RelayWrite

data class Published(
    val id: UUID,
    val slackTs: String,
    val slackChannel: String,
) : RelayWrite

data class Reservation(
    val id: UUID? = null,
    val channel: String? = null,
    val text: String? = null,
    val slackChannel: String? = null,
    val slackThreadTs: String? = null,
    val status: String,
)

data class SavedResponse(
    val receipt: Receipt? = null,
    val reservation: Reservation? = null,
)

data class Replay(
    val scope: String,
    val fingerprint: String,
    val response: SavedResponse,
    val created: Long,
)

data class Dispatch(
    val post: Post,
    val reconcile: Boolean,
    val mention: String?,
)

data class Outcome(
    val status: String,
    val ts: String?,
    val retryAfterSeconds: Long?,
)

data class DeliveryStatus(
    val id: UUID,
    val publication: Publication,
    val recipients: List<RecipientStatus>,
)

data class RecipientStatus(
    val agent: String,
    val kind: String,
    val state: String,
    val delayed: Boolean,
)

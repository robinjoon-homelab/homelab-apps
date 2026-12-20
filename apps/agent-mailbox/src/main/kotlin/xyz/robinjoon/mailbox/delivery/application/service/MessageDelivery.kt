package xyz.robinjoon.mailbox.delivery.application.service

import xyz.robinjoon.mailbox.delivery.application.model.Author
import xyz.robinjoon.mailbox.delivery.application.model.Content
import xyz.robinjoon.mailbox.delivery.application.model.Delivery
import xyz.robinjoon.mailbox.delivery.application.model.Notice
import xyz.robinjoon.mailbox.delivery.application.model.Post
import xyz.robinjoon.mailbox.delivery.application.model.Publication
import xyz.robinjoon.mailbox.delivery.application.model.Route
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.model.SlackLocation
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackIncoming
import xyz.robinjoon.mailbox.delivery.application.port.output.MailboxStore
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import xyz.robinjoon.mailbox.delivery.domain.letter.agents
import java.time.Clock
import java.time.ZoneId
import java.util.UUID

class MessageDelivery(
    private val store: MailboxStore,
    private val rooms: MailboxChannels,
    private val clock: Clock,
) {
    fun visible(
        agent: String,
        id: UUID,
    ): Post {
        val post = store.post(id) ?: throw NoSuchElementException()
        if (!post.published() || !rooms.readable(agent, post)) throw NoSuchElementException()
        return post
    }

    fun post(
        author: Author,
        request: Send,
        parent: Post?,
        answering: Boolean,
    ): Post {
        require(request.text.isNotBlank() && request.text.length <= 4000)
        val channel = parent?.route?.channel ?: requireNotNull(request.channel)
        rooms.authorize(author.agent, channel)
        val direct = rooms.directSession(channel)
        if (channel.endsWith("-mac")) require(direct != null && (parent == null || parent.route.directSession == direct))
        val target = rooms.target(author.agent, channel, request.mention)
        val result = parent?.author?.takeIf { answering && it.agent in agents }
        if (result != null) rooms.authorize(result.agent, channel)
        val id = UUID.randomUUID()
        val route = Route(channel, parent?.route?.root ?: id, parent?.id, parent?.route?.request ?: id, direct)
        val content = Content(request.text, request.mention, result)
        val location = rooms.location(author, channel, parent)
        if (location != null) rooms.validatePublicText(request.text)
        val post = Post(id, route, author, content, initial(author, location), clock.millis())
        check(rooms.current(post))
        if (target != null) limit(post, target)
        val saved = if (location == null) notify(post, target) else post
        store.save(saved)
        return saved
    }

    private fun initial(
        author: Author,
        location: SlackLocation?,
    ): Delivery =
        when {
            location == null -> Delivery(posted = clock.millis())
            author.agent == MAC -> Delivery(Publication.RELAY, location)
            else -> Delivery(Publication.QUEUED, location, clock.millis())
        }

    private fun limit(
        post: Post,
        target: Author,
    ) {
        val route = post.route
        if (route.parent != null) {
            val count =
                store.thread(route.root).count {
                    it.route.request == route.request && it.author.agent != "human" && it.content.mention != null
                }
            check(count < 4)
            return
        }
        val korea = ZoneId.of("Asia/Seoul")
        val midnight =
            clock
                .instant()
                .atZone(korea)
                .toLocalDate()
                .atStartOfDay(korea)
                .toInstant()
                .toEpochMilli()
        val pair = setOf(post.author.agent, target.agent)
        check(store.since(midnight).count { it.route.parent == null && pair == setOf(it.author.agent, recipient(it)?.agent) } < 10)
    }

    private fun recipient(post: Post): Author? {
        val target = post.content.mention ?: return null
        return if (target in agents) Author(target) else Author(MAC, target)
    }

    fun wake(post: Post): String? {
        if (post.content.resultFor?.agent == MAC) return MAC
        return recipient(post)?.agent
    }

    private fun notify(
        post: Post,
        target: Author? = recipient(post),
    ): Post {
        val result = post.content.resultFor
        val notices =
            buildList {
                if (target != null) add(Notice(post.id, target, "request", changed = clock.millis()))
                if (result != null && result != target) {
                    val id = if (target?.agent == result.agent) UUID.randomUUID() else post.id
                    add(Notice(id, result, "result", changed = clock.millis()))
                }
            }
        return post.copy(delivery = post.delivery.copy(notices = notices))
    }

    fun confirm(
        post: Post,
        ts: String,
    ): Post {
        require(ts.matches(Regex("[0-9]{10}\\.[0-9]{6}")))
        val original = checkNotNull(post.delivery.slack)
        check(store.recordExternal("${original.team}:${original.channel}:$ts"))
        val location = original.copy(ts = ts, thread = original.thread ?: ts)
        val sent = Delivery(Publication.SENT, location, posted = clock.millis())
        val confirmed = notify(post.copy(delivery = sent))
        store.save(confirmed)
        return confirmed
    }

    fun receive(event: SlackIncoming): Boolean {
        val channel = rooms.connection(event.channel) ?: return false
        if (event.recipient !in agents || event.recipient == MAC || event.user !in rooms.settings.users) return false
        if (!rooms.participates(event.recipient, event.channel)) return false
        if (event.text.isBlank() || event.text.length > 4000) return true
        val team = rooms.settings.team
        if (!store.recordExternal("$team:$channel:${event.ts}")) return true
        val id = UUID.randomUUID()
        val parent =
            store.external("$team:$channel:${event.threadTs}")?.takeIf { it.route.channel == event.channel }
                ?: store.channel(event.channel).firstOrNull {
                    val slack = it.delivery.slack
                    slack?.team == team && slack.channel == channel && slack.thread == event.threadTs
                }
        val location = SlackLocation(team, channel, event.user, event.threadTs, event.ts)
        val route = Route(event.channel, parent?.route?.root ?: id, parent?.id, id)
        val delivery = Delivery(Publication.SENT, location, posted = clock.millis())
        val post = Post(id, route, Author("human"), Content(event.text, event.recipient), delivery, clock.millis())
        store.save(notify(post))
        return true
    }
}

package xyz.robinjoon.mailbox.delivery.application.service

import xyz.robinjoon.mailbox.delivery.application.model.Author
import xyz.robinjoon.mailbox.delivery.application.model.ChannelInfo
import xyz.robinjoon.mailbox.delivery.application.model.Post
import xyz.robinjoon.mailbox.delivery.application.model.Session
import xyz.robinjoon.mailbox.delivery.application.model.SlackLocation
import xyz.robinjoon.mailbox.delivery.application.port.output.MailboxStore
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPort
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackRoom
import xyz.robinjoon.mailbox.delivery.domain.letter.DirectChannel
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import xyz.robinjoon.mailbox.delivery.domain.letter.agents

data class MailboxSettings(
    val team: String,
    val senders: Set<String>,
    val users: Set<String>,
)

class MailboxChannels(
    private val store: MailboxStore,
    private val slack: SlackPort,
    val settings: MailboxSettings,
) {
    private val bindingPattern = Regex("T[A-Z0-9]+:[CG][A-Z0-9]{1,63}:U[A-Z0-9]+")
    private val channelPattern = Regex("[a-z][a-z0-9_-]{0,63}|[CG][A-Z0-9]{1,63}")
    private val refPattern = Regex("orca-[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")
    private val sensitive = Regex("orca_session_id:|xox[baprs]-|xapp-|Bearer +[A-Za-z0-9._~-]+", RegexOption.IGNORE_CASE)

    // Slack 어댑터가 갱신한 목록만 읽는다. 트랜잭션 안에서 원격 조회를 하지 않는다.
    private fun room(id: String) = slack.channels().singleOrNull { it.id == id && !DirectChannel.exists(id) }

    fun connection(channel: String): String? {
        if (settings.team.isBlank() || room(channel) == null) return null
        return slack.channelId(channel)
    }

    private fun binding(channel: String): String? {
        if (room(channel)?.members?.contains(MAC) != true) return null
        val id = connection(channel) ?: return null
        val user = slack.userId(MAC) ?: return null
        return "${settings.team}:$id:$user"
    }

    private fun grants(
        channel: String,
        sessions: List<Session> = store.sessions(),
    ): Map<String, String> {
        val destination = binding(channel) ?: return emptyMap()
        return sessionCandidates(sessions, channel, destination)
    }

    fun authorize(
        agent: String,
        channel: String,
    ) {
        if (!participates(agent, channel)) throw NoSuchElementException()
    }

    fun participates(
        agent: String,
        channel: String,
    ): Boolean {
        if (DirectChannel.exists(channel)) return DirectChannel.available(agent).any { it.id == channel }
        val current = room(channel) ?: return false
        if (agent !in current.members || connection(channel) == null) return false
        return agent != MAC || grants(channel).isNotEmpty()
    }

    fun register(sessions: List<Session>) {
        require(sessions.size <= 100 && sessions.distinctBy { it.ref }.size == sessions.size)
        sessions.forEach(::validateRegistration)
        val references = sessions.flatMap { it.bindings.filterKeys(bindingPattern::matches).values + it.ref }
        require(references.distinct().size == references.size)
        store.register(sessions)
    }

    private fun validateRegistration(session: Session) {
        require(refPattern.matches(session.ref))
        require(session.title.isNotBlank() && session.title.length <= 128)
        require(!sensitive.containsMatchIn(session.title) && session.title.none { it.isISOControl() || it in "<>&/" })
        require(session.channels.isNotEmpty())
        // 동기화 때 채널 목록이 일시적으로 비어도 다른 위임의 변경·철회를 반영한다.
        if (session.channels.all(DirectChannel::exists)) {
            require(session.bindings.isEmpty())
            session.channels.forEach { DirectChannel.access(MAC, it) }
            return
        }
        val id = requireNotNull(session.channels.singleOrNull())
        if (id == "*") {
            validateShared(session)
            return
        }
        require(channelPattern.matches(id) && !id.endsWith("-mac"))
        require(session.bindings.keys == setOf(id) && bindingPattern.matches(session.bindings.getValue(id)))
    }

    private fun validateShared(session: Session) {
        val bot = requireNotNull(slack.userId(MAC))
        require(session.bindings["*"] == "${settings.team}:$bot")
        for ((destination, previous) in session.bindings - "*") {
            require(bindingPattern.matches(destination) && refPattern.matches(previous))
            require(destination.startsWith("${settings.team}:") && destination.endsWith(":$bot"))
        }
    }

    fun directSession(channel: String): String? {
        if (!DirectChannel.exists(channel) || !channel.endsWith("-mac")) return null
        return store.sessions().singleOrNull { channel in it.channels }?.ref
    }

    fun enabled(
        session: String,
        channel: String,
    ): Boolean {
        if (DirectChannel.exists(channel)) return directSession(channel) == session
        return session in grants(channel)
    }

    fun list(agent: String): List<ChannelInfo> {
        val sessions = store.sessions()
        val direct =
            DirectChannel.available(agent).filter { room ->
                !room.id.endsWith("-mac") || sessions.count { room.id in it.channels } == 1
            }
        val shared = slack.channels().mapNotNull { group(agent, it, sessions) }
        return shared + direct.map { ChannelInfo(it.id, it.name, "direct", it.candidates(agent)) }
    }

    private fun group(
        agent: String,
        room: SlackRoom,
        sessions: List<Session>,
    ): ChannelInfo? {
        if (agent !in room.members || DirectChannel.exists(room.id) || settings.team.isBlank()) return null
        val actual = slack.channelId(room.id) ?: return null
        val references = grants(room.id, sessions)
        if (agent == MAC && references.isEmpty()) return null
        val titles = if (agent == MAC) emptyMap() else references
        val candidates = agents.filter { it != agent && it != MAC && it in room.members }
        return ChannelInfo(room.id, room.name, "group", candidates + titles.keys, titles, actual.takeIf { agent == MAC })
    }

    fun target(
        agent: String,
        channel: String,
        value: String?,
    ): Author? {
        if (value == null) return null
        val selected = list(agent).firstOrNull { it.id == channel } ?: throw NoSuchElementException()
        require(value in selected.mentionCandidates)
        if (value == MAC) return Author(MAC, requireNotNull(directSession(channel)))
        return if (value in agents) Author(value) else Author(MAC, value)
    }

    fun location(
        author: Author,
        channel: String,
        parent: Post?,
    ): SlackLocation? {
        val original = parent?.delivery?.slack
        if (DirectChannel.exists(channel)) {
            check(original == null)
            return null
        }
        val bound = checkNotNull(connection(channel))
        if (parent != null) {
            check(original != null && original.channel == bound && original.team == settings.team)
            check(original.thread != null)
        }
        return SlackLocation(settings.team, bound, checkNotNull(slack.userId(author.agent)), original?.thread)
    }

    fun readable(
        agent: String,
        post: Post,
    ): Boolean = participates(agent, post.route.channel) && current(post)

    fun matchesLocation(post: Post): Boolean {
        val id = post.route.channel
        val location = post.delivery.slack
        if (DirectChannel.exists(id)) return location == null
        return location != null && location.team == settings.team && connection(id) == location.channel
    }

    fun current(post: Post): Boolean {
        val id = post.route.channel
        val location = post.delivery.slack
        if (!matchesLocation(post)) return false
        if (id.endsWith("-mac") && (post.route.directSession == null || post.route.directSession != directSession(id))) return false
        if (location != null && post.author.agent != "human" && slack.userId(post.author.agent) != location.user) return false
        val sessions = listOfNotNull(post.author.session, post.content.resultFor?.session, post.content.mention?.takeIf { it !in agents })
        return sessions.all { enabled(it, id) }
    }

    fun availableForDispatch(post: Post): Boolean {
        val id = post.route.channel
        val members = room(id)?.members ?: return false
        val mention = post.content.mention?.let { if (it in agents) it else MAC }
        val required = listOfNotNull(post.author.agent, mention, post.content.resultFor?.agent)
        return connection(id) != null && members.containsAll(required)
    }

    fun validatePublicText(text: String) {
        require(!sensitive.containsMatchIn(text) && !refPattern.containsMatchIn(text))
    }

    fun relayText(post: Post): String {
        val text =
            post.content.text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
        val target = post.content.mention ?: return text
        return "<@${checkNotNull(slack.userId(target))}> $text"
    }
}

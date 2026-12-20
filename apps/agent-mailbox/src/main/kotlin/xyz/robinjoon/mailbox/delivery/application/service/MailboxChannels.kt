package xyz.robinjoon.mailbox.delivery.application.service

import xyz.robinjoon.mailbox.delivery.application.model.Author
import xyz.robinjoon.mailbox.delivery.application.model.ChannelInfo
import xyz.robinjoon.mailbox.delivery.application.model.Post
import xyz.robinjoon.mailbox.delivery.application.model.Session
import xyz.robinjoon.mailbox.delivery.application.model.SlackLocation
import xyz.robinjoon.mailbox.delivery.application.port.output.MailboxStore
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPort
import xyz.robinjoon.mailbox.delivery.domain.letter.Channel
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import xyz.robinjoon.mailbox.delivery.domain.letter.PLANNING
import xyz.robinjoon.mailbox.delivery.domain.letter.agents

data class MailboxSettings(
    val team: String,
    val relayChannels: Set<String>,
    val senders: Set<String>,
    val users: Set<String>,
)

class MailboxChannels(
    private val store: MailboxStore,
    private val slack: SlackPort,
    val settings: MailboxSettings,
) {
    private val refPattern = Regex("orca-[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")
    private val sensitive = Regex("orca_session_id:|xox[baprs]-|xapp-|Bearer +[A-Za-z0-9._~-]+", RegexOption.IGNORE_CASE)

    fun connection(channel: String): String? = if (channel == PLANNING) slack.channelId(channel) else null

    private fun delegated(channel: String) = channel in settings.relayChannels && connection(channel) != null && slack.userId(MAC) != null

    fun authorize(
        agent: String,
        channel: String,
    ) {
        if (agent == MAC && delegated(channel)) return
        Channel.access(agent, channel)
    }

    fun register(sessions: List<Session>) {
        require(sessions.size <= 100 && sessions.distinctBy { it.ref }.size == sessions.size)
        for (session in sessions) {
            require(refPattern.matches(session.ref))
            require(session.title.isNotBlank() && session.title.length <= 128)
            require(!sensitive.containsMatchIn(session.title) && session.title.none { it.isISOControl() || it in "<>&/" })
            require(session.channels.isNotEmpty())
            for (channel in session.channels) authorize(MAC, channel)
        }
        store.register(sessions)
    }

    fun directSession(channel: String): String? {
        if (!channel.endsWith("-mac")) return null
        return store.sessions().singleOrNull { channel in it.channels }?.ref
    }

    fun enabled(
        session: String,
        channel: String,
    ): Boolean {
        if (channel != PLANNING) return directSession(channel) == session
        if (!delegated(channel)) return false
        return store.sessions().any { it.ref == session && channel in it.channels }
    }

    fun list(agent: String): List<ChannelInfo> {
        val direct = Channel.available(agent)
        val rooms = if (agent == MAC) direct + Channel.available("dot").filter { delegated(it.id) } else direct
        return rooms.filter { !it.id.endsWith("-mac") || directSession(it.id) != null }.map { room ->
            val titles = titles(agent, room.id)
            val candidates = if (agent == MAC && room.id == PLANNING) agents - MAC else room.candidates(agent)
            ChannelInfo(room.id, room.name, room.visibility, candidates + titles.keys, titles)
        }
    }

    private fun titles(
        agent: String,
        channel: String,
    ): Map<String, String> {
        if (agent == MAC || !delegated(channel)) return emptyMap()
        return store.sessions().filter { channel in it.channels }.associate { it.ref to it.title }
    }

    fun target(
        agent: String,
        channel: String,
        value: String?,
    ): Author? {
        if (value == null) return null
        val room = list(agent).firstOrNull { it.id == channel } ?: throw NoSuchElementException()
        require(value in room.mentionCandidates)
        if (value == MAC) return Author(MAC, requireNotNull(directSession(channel)))
        return if (value in agents) Author(value) else Author(MAC, value)
    }

    fun location(
        author: Author,
        channel: String,
        parent: Post?,
    ): SlackLocation? {
        val bound = connection(channel)
        val original = parent?.delivery?.slack
        if (parent != null) {
            check(bound == original?.channel && (original == null || original.team == settings.team))
            check(original == null || original.thread != null)
        }
        if (bound == null) return null
        check(settings.team.isNotBlank())
        val sender = checkNotNull(slack.userId(author.agent))
        return SlackLocation(settings.team, bound, sender, original?.thread)
    }

    fun current(post: Post): Boolean {
        val room = post.route.channel
        if (!Channel.exists(room)) return false
        if (room.endsWith("-mac")) {
            val pinned = post.route.directSession ?: return false
            if (pinned != directSession(room)) return false
        }
        val location = post.delivery.slack
        if (location != null && (location.team != settings.team || connection(room) != location.channel)) return false
        val sessions = listOfNotNull(post.author.session, post.content.resultFor?.session, post.content.mention?.takeIf { it !in agents })
        if (!sessions.all { enabled(it, room) }) return false
        return location == null || post.author.agent == "human" || slack.userId(post.author.agent) == location.user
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

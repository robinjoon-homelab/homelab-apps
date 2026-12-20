package xyz.robinjoon.mailbox.delivery.adapter.outbound.slack

import tools.jackson.databind.JsonNode
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackCursorStore
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import java.time.Instant

internal class SlackWorkspace(
    val team: String,
    val channels: Map<String, String>,
    val clients: Map<String, SlackApi>,
    val cursors: SlackCursorStore?,
    orca: String?,
    private val relayChannels: Set<String> = emptySet(),
) {
    val users =
        clients.mapValues { (_, api) ->
            val identity = api.call("auth.test")
            require(identity.path("team_id").asString("") == team && identity.has("bot_id"))
            identity.path("user_id").asString("").also { require(it.matches(Regex("U[A-Z0-9]+"))) }
        } + listOfNotNull(orca?.let { MAC to it }).toMap()

    init {
        require(users.values.distinct().size == users.size)
    }

    @Volatile private var relayAvailable = relayChannels.isEmpty()

    fun userId(agent: String): String? = if (agent == MAC && !relayAvailable) null else users[agent]

    fun refreshRelay() {
        val orca = users[MAC] ?: return
        if (relayChannels.isEmpty()) return
        relayAvailable =
            try {
                val api = clients.values.first()
                relayChannels.all { room ->
                    val channel = channels[room] ?: return@all false
                    orca in api.members(channel)
                }
            } catch (failure: SlackFailure) {
                if (failure.waitSeconds != null) return
                false
            }
    }

    fun scope(
        agent: String,
        channel: String,
    ) = "$team:$channel:${users.getValue(agent)}"

    fun track(
        channel: String,
        thread: String,
        since: String,
    ) {
        clients.keys.forEach { cursors?.track(scope(it, channel), thread, since) }
    }

    fun initialize() {
        val now = nowTs()
        channels.values.forEach { track(it, "", now) }
    }

    fun nowTs(): String {
        val instant = Instant.now()
        return "${instant.epochSecond}." + (instant.nano / 1000).toString().padStart(6, '0')
    }
}

internal class SlackRecovery(
    private val workspace: SlackWorkspace,
    private val agent: String,
    private val receive: (String, String, JsonNode) -> Boolean?,
) {
    private val api = workspace.clients.getValue(agent)
    private val cursors = requireNotNull(workspace.cursors)

    fun envelope(frame: JsonNode): Boolean {
        val payload = frame.path("payload")
        val event = payload.path("event")
        if (frame.path("type").asString("") != "events_api" || event.path("type").asString("") != "app_mention") return true
        if (payload.path("team_id").asString("") != workspace.team) return true
        val channel = event.path("channel").asString("")
        if (channel !in workspace.channels.values) return true
        return deliver(channel, event)
    }

    private fun deliver(
        channel: String,
        event: JsonNode,
    ): Boolean {
        if (event.path("channel").asString(channel) != channel) return true
        val logical =
            workspace.channels.entries
                .single { it.value == channel }
                .key
        val accepted = receive(agent, logical, event) ?: return true
        if (!accepted) return false
        val ts = event.path("ts").asString()
        workspace.track(channel, event.path("thread_ts").asString(ts), ts)
        return true
    }

    fun recover() {
        val until = workspace.nowTs()
        workspace.channels.values.forEach { channel ->
            val scope = workspace.scope(agent, channel)
            val positions = cursors.positions(scope)
            recoverRange(channel, "", positions.getValue(""), until)
            for ((thread, since) in (cursors.positions(scope) - "").entries.sortedBy { it.value }) {
                recoverRange(channel, thread, since, until)
            }
        }
    }

    private fun recoverRange(
        channel: String,
        thread: String,
        since: String,
        until: String,
    ) {
        val range = mapOf("oldest" to since, "latest" to until, "inclusive" to true)
        try {
            for (message in api.messages(channel, thread.ifEmpty { null }, range)) {
                if (!deliver(channel, message)) throw SlackFailure("storage")
            }
            cursors.advance(workspace.scope(agent, channel), thread, until)
        } catch (failure: SlackFailure) {
            if (failure.reason != "thread_not_found") throw failure
        }
    }
}

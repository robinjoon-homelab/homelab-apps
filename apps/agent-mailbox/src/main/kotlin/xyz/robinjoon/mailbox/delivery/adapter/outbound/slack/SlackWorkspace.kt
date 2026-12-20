package xyz.robinjoon.mailbox.delivery.adapter.outbound.slack

import tools.jackson.databind.JsonNode
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackCursorStore
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackRoom
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import java.time.Instant
import java.util.concurrent.TimeUnit

internal class SlackWorkspace(
    val team: String,
    aliases: Map<String, String>,
    val clients: Map<String, SlackApi>,
    val cursors: SlackCursorStore?,
    orca: String?,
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

    private val names = aliases.entries.associate { it.value to it.key }

    private class Snapshot(
        val rooms: Map<String, SlackRoom>,
        val started: Long,
        val checked: Map<String, String>,
    )

    private val initial = nowTs()

    @Volatile private var snapshot = Snapshot(emptyMap(), System.nanoTime(), emptyMap())

    fun rooms(): Map<String, SlackRoom> {
        val current = snapshot
        if (System.nanoTime() - current.started > TimeUnit.SECONDS.toNanos(180)) return emptyMap()
        return current.rooms
    }

    fun channelId(logical: String) = rooms().entries.singleOrNull { it.value.id == logical }?.key

    @Synchronized
    fun refresh() {
        val checked = snapshot.checked.toMutableMap()
        val started = System.nanoTime()
        val since = nowTs()
        val listings =
            clients.mapValues { (agent, api) ->
                try {
                    val listing = api.rooms()
                    checked[agent] = since
                    listing
                } catch (failure: SlackFailure) {
                    reportSlackFailure("채널 조회", failure)
                    emptyMap()
                }
            }
        val discovered =
            listings.values
                .flatMap { it.keys }
                .distinct()
                .associateWith { channel ->
                    val agents = listings.filterValues { channel in it }.keys
                    val name = listings.getValue(agents.first()).getValue(channel)
                    val members = channelMembers(channel, agents.toList())
                    SlackRoom(names[channel] ?: channel, name, members)
                }.filterValues { it.members.isNotEmpty() }
        initialize(discovered)
        snapshot = Snapshot(discovered, started, checked)
    }

    private fun channelMembers(
        channel: String,
        agents: List<String>,
    ): Set<String> {
        val orca = users[MAC] ?: return agents.toSet()
        val expected = agents.map { users.getValue(it) }.toSet() + orca
        // 채널마다 첫 조회 앱을 분산하고, 조회 실패 시에만 다른 앱을 시도한다.
        val start = channel.hashCode().mod(agents.size)
        for (offset in agents.indices) {
            val agent = agents[(start + offset) % agents.size]
            try {
                val found = clients.getValue(agent).members(channel, expected)
                val present = agents.filter { users.getValue(it) in found }.toSet()
                return if (present.isNotEmpty() && orca in found) present + MAC else present
            } catch (failure: SlackFailure) {
                reportSlackFailure("참여자 조회", failure)
            }
        }
        // 각 앱이 직접 조회한 참여 목록만 남기고 Orca 중계는 닫는다.
        return agents.toSet()
    }

    private fun initialize(discovered: Map<String, SlackRoom>) {
        val previous = rooms()
        for ((channel, room) in discovered) {
            val added = room.members - previous[channel]?.members.orEmpty() - MAC
            for (agent in added) cursors?.track(scope(agent, channel), "", snapshot.checked[agent] ?: initial)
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
        (rooms()[channel]?.members.orEmpty() - MAC).forEach { cursors?.track(scope(it, channel), thread, since) }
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
        if (!channel.matches(Regex("[CG][A-Z0-9]{1,63}"))) return true
        if (channel !in channels()) return receiveNewChannel(channel, event)
        if (!participates(channel)) return true
        return deliver(channel, event)
    }

    private fun receiveNewChannel(
        channel: String,
        event: JsonNode,
    ): Boolean {
        if (!participates(channel)) return true
        workspace.refresh()
        if (channel !in channels()) return false
        return deliver(channel, event)
    }

    private fun participates(channel: String) = api.members(channel, setOf(workspace.users.getValue(agent))).isNotEmpty()

    private fun deliver(
        channel: String,
        event: JsonNode,
    ): Boolean {
        if (event.path("channel").asString(channel) != channel) return true
        val room = workspace.rooms()[channel] ?: return false
        if (agent !in room.members) return false
        val logical = room.id
        val accepted = receive(agent, logical, event) ?: return true
        if (!accepted) return false
        val ts = event.path("ts").asString()
        workspace.track(channel, event.path("thread_ts").asString(ts), ts)
        return true
    }

    fun channels(): Set<String> = workspace.rooms().filterValues { agent in it.members }.keys

    fun recover(until: String = workspace.nowTs()) {
        val failures = mutableListOf<SlackFailure>()
        channels().forEach { channel ->
            try {
                failures.addAll(recoverChannel(channel, until))
            } catch (failure: SlackFailure) {
                failures.add(failure)
            }
        }
        failures.maxByOrNull { it.waitSeconds ?: 0L }?.let { throw it }
    }

    private fun recoverChannel(
        channel: String,
        until: String,
    ): List<SlackFailure> {
        val scope = workspace.scope(agent, channel)
        val positions = cursors.positions(scope)
        if (positions.values.all { it >= until }) return emptyList()
        if (!participates(channel)) throw SlackFailure("not_in_channel")
        val history = recoverRange(channel, "", positions.getValue(""), until)
        // 채널 이력을 읽으며 새로 등록된 스레드도 이번 복구에 포함한다.
        val threads = (cursors.positions(scope) - "").entries.sortedBy { it.value }
        return listOfNotNull(history) +
            threads.mapNotNull { (thread, since) ->
                recoverRange(channel, thread, since, until)
            }
    }

    private fun recoverRange(
        channel: String,
        thread: String,
        since: String,
        until: String,
    ): SlackFailure? {
        if (since >= until) return null
        val range = mapOf("oldest" to since, "latest" to until, "inclusive" to true)
        try {
            for (message in api.messages(channel, thread.ifEmpty { null }, range)) {
                if (!deliver(channel, message)) throw SlackFailure("storage")
            }
            cursors.advance(workspace.scope(agent, channel), thread, until)
        } catch (failure: SlackFailure) {
            if (failure.reason != "thread_not_found") return failure
        }
        return null
    }
}

package xyz.robinjoon.mailbox.delivery.adapter.outbound.slack

import tools.jackson.databind.JsonNode
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackOutcome
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPort
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPost
import java.time.Clock

internal class SlackPublisher(
    private val workspace: SlackWorkspace,
    private val clock: Clock = Clock.systemUTC(),
) : SlackPort {
    private val nextPost = mutableMapOf<Pair<String, String>, Long>()
    private val timestamp = Regex("[0-9]{10}[.][0-9]{6}")

    override fun channels() = workspace.rooms().values.toList()

    override fun channelId(channel: String) = workspace.channelId(channel)

    override fun userId(agent: String) = workspace.users[agent]

    override fun publish(post: SlackPost): SlackOutcome {
        val channel = channelId(post.channel) ?: return SlackOutcome("HELD")
        val api = workspace.clients[post.agent] ?: return SlackOutcome("HELD")
        val target = post.mention?.let { userId(it) ?: return SlackOutcome("HELD") }
        if (post.mention == post.agent || post.text.isBlank()) return SlackOutcome("HELD")
        try {
            if (!allowed(api, post, channel, target)) return SlackOutcome("HELD")
        } catch (failure: SlackFailure) {
            return preflightFailure(failure)
        }
        if (!reserve(post.agent, channel)) return SlackOutcome("RETRY", retryAfterSeconds = 1)
        return try {
            val result = api.call("chat.postMessage", fields(post, channel, target))
            if (result.path("channel").asString("") != channel) return SlackOutcome("UNKNOWN")
            receipt(channel, post.threadTs, result.path("ts").asString(""))
        } catch (failure: SlackFailure) {
            when (failure.reason) {
                "ratelimited" -> SlackOutcome("RETRY", retryAfterSeconds = failure.waitSeconds)

                "channel_not_found", "not_in_channel", "missing_scope", "is_archived", "thread_not_found",
                "invalid_auth", "token_revoked", "msg_too_long", "restricted_action", "no_permission",
                -> SlackOutcome("HELD")

                else -> SlackOutcome("UNKNOWN")
            }
        }
    }

    private fun preflightFailure(failure: SlackFailure): SlackOutcome =
        when (failure.reason) {
            "ratelimited", "unknown", "internal_error", "service_unavailable" -> {
                SlackOutcome("RETRY", retryAfterSeconds = failure.waitSeconds ?: 30)
            }

            else -> {
                SlackOutcome("HELD")
            }
        }

    @Synchronized
    private fun reserve(
        agent: String,
        channel: String,
    ): Boolean {
        val now = clock.millis()
        val key = agent to channel
        if ((nextPost[key] ?: 0L) > now) return false
        nextPost[key] = now + 1000
        return true
    }

    private fun allowed(
        api: SlackApi,
        post: SlackPost,
        channel: String,
        target: String?,
    ): Boolean {
        val room = workspace.rooms()[channel] ?: return false
        if (post.agent !in room.members || (post.mention != null && post.mention !in room.members)) return false
        val members = api.members(channel)
        if (userId(post.agent) !in members || (target != null && target !in members)) return false
        return threadExists(api, channel, post.threadTs)
    }

    private fun threadExists(
        api: SlackApi,
        channel: String,
        thread: String?,
    ): Boolean {
        val root = thread ?: return true
        if (!root.matches(timestamp)) return false
        val parent = api.messages(channel, root, emptyMap()).firstOrNull() ?: return false
        return parent.path("ts").asString("") == root && parent.path("subtype").asString("") !in setOf("tombstone", "message_deleted")
    }

    private fun fields(
        post: SlackPost,
        channel: String,
        target: String?,
    ): Map<String, Any> {
        val escaped =
            post.text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
        val text = if (target == null) escaped else "<@$target> $escaped"
        val dispatch = requireNotNull(workspace.cursors).dispatchId(post.id)
        val metadata = mapOf("event_type" to "mailbox_delivery", "event_payload" to mapOf("dispatch_id" to dispatch.toString()))
        return buildMap {
            put("channel", channel)
            put("text", text)
            put("metadata", metadata)
            put("unfurl_links", false)
            put("unfurl_media", false)
            put("parse", "none")
            if (post.threadTs != null) put("thread_ts", post.threadTs)
        }
    }

    override fun reconcile(post: SlackPost): SlackOutcome {
        val channel = channelId(post.channel) ?: return SlackOutcome("HELD")
        val api = workspace.clients[post.agent] ?: return SlackOutcome("HELD")
        if (post.agent !in workspace.rooms()[channel]?.members.orEmpty()) return SlackOutcome("HELD")
        return try {
            val rows = api.messages(channel, post.threadTs, mapOf("include_all_metadata" to true))
            val external = post.copy(id = requireNotNull(workspace.cursors).dispatchId(post.id))
            val match = rows.filter { matches(it, external, channel) }.singleOrNull() ?: return SlackOutcome("HELD")
            receipt(channel, post.threadTs, match.path("ts").asString(""))
        } catch (failure: SlackFailure) {
            val outcome = preflightFailure(failure)
            if (outcome.status == "RETRY") outcome.copy(status = "UNKNOWN") else outcome
        }
    }

    private fun matches(
        row: JsonNode,
        post: SlackPost,
        channel: String,
    ): Boolean {
        val ts = row.path("ts").asString("")
        val root = row.path("thread_ts").asString(ts)
        if (root != (post.threadTs ?: ts) || post.threadTs == ts) return false
        if (row.path("user").asString("") != userId(post.agent) || row.path("channel").asString(channel) != channel) return false
        val metadata = row.path("metadata")
        return metadata.path("event_type").asString("") == "mailbox_delivery" &&
            metadata.path("event_payload").path("dispatch_id").asString("") == post.id.toString()
    }

    private fun receipt(
        channel: String,
        thread: String?,
        ts: String,
    ): SlackOutcome {
        if (!ts.matches(timestamp)) return SlackOutcome("UNKNOWN")
        workspace.track(channel, thread ?: ts, ts)
        return SlackOutcome("SENT", ts)
    }
}

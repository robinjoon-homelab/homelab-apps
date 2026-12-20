package xyz.robinjoon.mailbox.delivery.adapter.inbound.slack

import tools.jackson.databind.JsonNode
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackInbox
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackIncoming

class SlackMentions(
    private val team: String,
    private val users: Set<String>,
    private val bots: Map<String, String>,
    private val inbox: SlackInbox,
) {
    private val mention = Regex("<@([UW][A-Z0-9]+)(?:[|][^>]*)?>")
    private val timestamp = Regex("[0-9]{10}[.][0-9]{6}")

    fun receive(
        agent: String,
        channel: String,
        message: JsonNode,
    ): Boolean? {
        if (!human(message)) return null
        val text = message.path("text").asString("")
        val targets =
            mention
                .findAll(text)
                .map { it.groupValues[1] }
                .distinct()
                .toList()
        if (targets.singleOrNull() != bots.getValue(agent)) return null
        val ts = message.path("ts").asString("")
        val thread = message.path("thread_ts").asString(ts)
        if (!ts.matches(timestamp) || !thread.matches(timestamp)) return null
        val body =
            text
                .replace(mention, "")
                .trim()
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
        if (body.isBlank()) return null
        return inbox.receive(SlackIncoming(channel, ts, thread, message.path("user").asString(), agent, body))
    }

    private fun human(message: JsonNode): Boolean {
        val user = message.path("user").asString("")
        if (user !in users || user in bots.values) return false
        if (message.has("bot_id") || message.has("bot_profile") || message.has("app_id")) return false
        if (message.has("subtype") || message.has("edited")) return false
        return listOf("team", "team_id", "user_team", "source_team").all { message.path(it).asString(team) == team }
    }
}

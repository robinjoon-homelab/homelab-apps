package xyz.robinjoon.mailbox.delivery.adapter.outbound.slack

import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Clock
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

internal class SlackFailure(
    val reason: String,
    val waitSeconds: Long? = null,
    cause: Throwable? = null,
    val status: Int? = null,
) : RuntimeException("Slack API 요청 실패", cause)

internal class SlackApi(
    private val botToken: String,
    private val appToken: String,
    private val client: HttpClient,
    private val clock: Clock = Clock.systemUTC(),
    private val base: URI = URI.create("https://slack.com/api/"),
) {
    private val deadlines = ConcurrentHashMap<String, Long>()
    private val json = JsonMapper.shared()

    fun call(
        method: String,
        fields: Map<String, Any> = emptyMap(),
    ): JsonNode {
        val remaining = (deadlines[method] ?: 0L) - clock.millis()
        if (remaining > 0) throw SlackFailure("ratelimited", (remaining + 999) / 1000, status = 429)
        val request = request(method, fields)
        val response =
            try {
                client.send(request, HttpResponse.BodyHandlers.ofString())
            } catch (failure: IOException) {
                throw SlackFailure("unknown", cause = failure)
            } catch (failure: InterruptedException) {
                Thread.currentThread().interrupt()
                throw SlackFailure("unknown", cause = failure)
            }
        if (response.statusCode() == 429) limited(method, response)
        if (response.statusCode() !in 200..299) throw SlackFailure("unknown", status = response.statusCode())
        val body =
            try {
                json.readTree(response.body())
            } catch (failure: JacksonException) {
                throw SlackFailure("unknown", cause = failure)
            }
        if (body.path("ok").asBoolean(false)) return body
        val reason = body.path("error").asString("unknown")
        if (reason == "ratelimited") limited(method, response)
        throw SlackFailure(reason)
    }

    private fun limited(
        method: String,
        response: HttpResponse<String>,
    ): Nothing {
        val delay =
            response
                .headers()
                .firstValue("Retry-After")
                .orElse("60")
                .toLongOrNull()
                ?.coerceAtLeast(1) ?: 60
        deadlines.merge(method, clock.millis() + delay * 1000, ::maxOf)
        throw SlackFailure("ratelimited", delay, status = 429)
    }

    private fun request(
        method: String,
        fields: Map<String, Any>,
    ): HttpRequest {
        val token = if (method == "apps.connections.open") appToken else botToken
        val builder =
            HttpRequest
                .newBuilder()
                .timeout(Duration.ofSeconds(12))
                .header("Authorization", "Bearer $token")
        if (method.startsWith("conversations.") || method == "users.conversations") {
            val params =
                fields.entries.joinToString("&") { (key, value) ->
                    "$key=" + URLEncoder.encode(value.toString(), Charsets.UTF_8)
                }
            return builder.uri(base.resolve("$method?$params")).GET().build()
        }
        val posting = method == "chat.postMessage"
        val type = if (posting) "application/json; charset=utf-8" else "application/x-www-form-urlencoded"
        val body = if (posting) json.writeValueAsString(fields) else ""
        return builder
            .uri(base.resolve(method))
            .header("Content-Type", type)
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
    }

    fun pages(
        method: String,
        fields: Map<String, Any>,
        key: String,
    ): Sequence<JsonNode> =
        sequence {
            var cursor = ""
            val seen = hashSetOf<String>()
            do {
                val query = if (cursor.isEmpty()) fields else fields + ("cursor" to cursor)
                val page = call(method, query)
                val rows = page.path(key)
                if (!rows.isArray) throw SlackFailure("incomplete")
                yieldAll(rows.toList())
                cursor = nextPage(page, seen)
                seen.add(cursor)
            } while (cursor.isNotEmpty())
        }

    private fun nextPage(
        page: JsonNode,
        seen: Set<String>,
    ): String {
        val cursor = page.path("response_metadata").path("next_cursor").asString("")
        if (cursor.isEmpty() && page.path("has_more").asBoolean(false)) throw SlackFailure("incomplete")
        if (cursor in seen) throw SlackFailure("incomplete")
        return cursor
    }

    fun rooms(): Map<String, String> {
        val query = mapOf("types" to "public_channel,private_channel", "exclude_archived" to true, "limit" to 200)
        return pages("users.conversations", query, "channels")
            .filter(::activeChannel)
            .associate { it.path("id").asString() to it.path("name").asString() }
    }

    private fun activeChannel(row: JsonNode): Boolean {
        if (row.path("is_archived").asBoolean(false) || row.path("is_member").asBoolean(true).not()) return false
        if (row.path("is_im").asBoolean(false) || row.path("is_mpim").asBoolean(false)) return false
        val id = row.path("id").asString("")
        if (id.startsWith("G") && !privateChannel(row)) return false
        return id.matches(Regex("[CG][A-Z0-9]{1,63}")) && row.path("name").asString("").isNotBlank()
    }

    private fun privateChannel(row: JsonNode): Boolean {
        val channel = row.path("is_channel").asBoolean(false) || row.path("is_group").asBoolean(false)
        return channel && row.path("is_mpim").isBoolean && !row.path("is_mpim").asBoolean()
    }

    fun members(
        channel: String,
        expected: Set<String>,
    ): Set<String> {
        val found = mutableSetOf<String>()
        val query = mapOf("channel" to channel, "limit" to 200)
        for (row in pages("conversations.members", query, "members")) {
            val user = row.asString("")
            if (user in expected) found.add(user)
            if (found.size == expected.size) break
        }
        return found.toSet()
    }

    fun messages(
        channel: String,
        thread: String?,
        filters: Map<String, Any>,
    ): Sequence<JsonNode> {
        val fields = filters + mapOf("channel" to channel, "limit" to 100)
        return if (thread == null) {
            pages("conversations.history", fields, "messages")
        } else {
            pages("conversations.replies", fields + ("ts" to thread), "messages")
        }
    }
}

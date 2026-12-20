package xyz.robinjoon.mailbox

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.mailbox.delivery.adapter.inbound.slack.SlackMentions
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackApi
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackConnection
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackFailure
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackListener
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackPublisher
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackRecovery
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackWorkspace
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.slackDiagnostic
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackInbox
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackIncoming
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackCursorStore
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPost
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.net.http.WebSocketHandshakeException
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.ConcurrentLinkedQueue

class SlackAdapterTest {
    private val json = JsonMapper.shared()
    private val root = "1700000000.000001"
    private val reply = "1700000001.000002"
    private val post = SlackPost(UUID.randomUUID(), "dot", "planning", root, "<@UFAKE> & <!here>", "mac/inbox")
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val requests = ConcurrentLinkedQueue<JsonNode>()
    private val cursors = Positions()
    private val base = URI.create("http://127.0.0.1:${server.address.port}/")
    private val api = SlackApi("test-bot", "test-app", HttpClient.newHttpClient(), base = base)
    private val letters = mutableSetOf<SlackIncoming>()
    private var healthy = true
    private var members = """["UDOT","UORCA"]"""
    private var deniedChannel: String? = null
    private val inbox =
        object : SlackInbox {
            override fun receive(event: SlackIncoming): Boolean {
                if (healthy) letters.add(event)
                return healthy
            }
        }

    private fun workspace(response: (HttpExchange) -> String): SlackWorkspace {
        server.createContext("/") { exchange ->
            val url = exchange.requestURI
            val auth = exchange.requestHeaders.getFirst("Authorization")
            val body =
                when {
                    url.toString().contains("test-") -> {
                        """{"ok":false}"""
                    }

                    url.path == "/apps.connections.open" && auth == "Bearer test-app" -> {
                        """{"ok":true,"url":"wss://wss-primary.slack.com/link/?ticket=redacted"}"""
                    }

                    auth != "Bearer test-bot" -> {
                        """{"ok":false}"""
                    }

                    url.path == "/auth.test" -> {
                        """{"ok":true,"team_id":"T1","bot_id":"B1","user_id":"UDOT"}"""
                    }

                    url.path == "/conversations.members" && "channel=$deniedChannel" in url.query -> {
                        """{"ok":false,"error":"channel_not_found"}"""
                    }

                    url.path == "/conversations.members" -> {
                        """{"ok":true,"members":$members}"""
                    }

                    else -> {
                        response(exchange)
                    }
                }
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(if (body == "limited") 429 else 200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        return SlackWorkspace("T1", mapOf("planning" to "C1"), mapOf("dot" to api), cursors, "UORCA")
    }

    @AfterEach
    fun close() = server.stop(0)

    @Test
    fun `발신 앱의 원래 스레드에서 선택한 사용자만 직접 멘션한다`() {
        val workspace =
            workspace { exchange ->
                if (exchange.requestURI.path == "/conversations.replies") {
                    """{"ok":true,"messages":[{"ts":"$root"}]}"""
                } else {
                    requests.add(json.readTree(exchange.requestBody))
                    """{"ok":true,"channel":"C1","ts":"$reply"}"""
                }
            }
        val publisher = SlackPublisher(workspace)
        assertTrue(api.call("apps.connections.open").path("ok").asBoolean())
        assertEquals("HELD", publisher.publish(post.copy(channel = "dot-mac")).status)
        assertEquals("HELD", publisher.publish(post.copy(agent = "mac/inbox")).status)
        assertEquals("HELD", publisher.publish(post.copy(mention = "muse")).status)
        assertEquals(reply, publisher.publish(post).ts)
        assertEquals("RETRY", publisher.publish(post).status)
        val body = requests.single()
        assertEquals("C1", body.path("channel").asString())
        assertEquals(root, body.path("thread_ts").asString())
        assertEquals("<@UORCA> &lt;@UFAKE&gt; &amp; &lt;!here&gt;", body.path("text").asString())
        assertEquals("""{"dispatch_id":"${cursors.dispatchId(post.id)}"}""", body.path("metadata").path("event_payload").toString())
    }

    @Test
    fun `응답이 끊기면 재게시 없이 이력 전체에서 유일한 영수증을 찾는다`() {
        val match = """{"user":"UDOT","ts":"$reply","thread_ts":"$root",
        "metadata":{"event_type":"mailbox_delivery","event_payload":{"dispatch_id":"${cursors.dispatchId(post.id)}"}}}"""
        var next = match
        val publisher =
            SlackPublisher(
                workspace { exchange ->
                    val uri = exchange.requestURI
                    when {
                        uri.path == "/chat.postMessage" -> {
                            requests.add(json.readTree(exchange.requestBody))
                            "broken"
                        }

                        !uri.query.contains("include_all_metadata=true") -> {
                            """{"ok":true,"messages":[{"ts":"$root"}]}"""
                        }

                        "cursor=next" in uri.query -> {
                            """{"ok":true,"messages":[$next]}"""
                        }

                        else -> {
                            """{"ok":true,"messages":[${match.replace("UDOT","UOTHER")}],"response_metadata":{"next_cursor":"next"}}"""
                        }
                    }
                },
            )
        assertEquals("UNKNOWN", publisher.publish(post).status)
        assertEquals(reply, publisher.reconcile(post).ts)
        next = "$match,$match"
        assertEquals("HELD", publisher.reconcile(post).status)
        next = match.replace(root, "1700000000.999999")
        assertEquals("HELD", publisher.reconcile(post).status)
        next = ""
        assertEquals("HELD", publisher.reconcile(post).status)
        assertEquals(1, requests.size)
    }

    @Test
    fun `호출 제한은 해당 메서드에만 적용하고 재시도 시간을 전달한다`() {
        val workspace =
            workspace {
                it.responseHeaders.add("Retry-After", "37")
                "limited"
            }
        val result = SlackPublisher(workspace).publish(post.copy(threadTs = null))
        assertEquals("RETRY", result.status)
        assertEquals(37L, result.retryAfterSeconds)
        val limited = assertThrows<SlackFailure> { api.call("chat.postMessage") }
        assertEquals("ratelimited", limited.reason)
        assertEquals("error=SlackFailure status=429", slackDiagnostic(limited))
        assertTrue(api.call("auth.test").path("ok").asBoolean())
    }

    private fun recovery(workspace: SlackWorkspace): SlackRecovery {
        val mentions = SlackMentions("T1", setOf("UHUMAN"), workspace.users, inbox)
        return SlackRecovery(workspace, "dot", mentions::receive)
    }

    private fun event() =
        """{"type":"app_mention","channel":"C1","user":"UHUMAN","ts":"$reply","thread_ts":"$root","text":"<@UDOT> 안녕 &amp;"}"""

    @Test
    fun `외부 발신과 봇과 복수 멘션은 무시하고 DB 실패에는 수신 확인을 보내지 않는다`() {
        val handler = recovery(workspace { "" })
        val frame = """{"type":"events_api","envelope_id":"env","payload":{"team_id":"T1","event":${event()}}}"""
        val ignored =
            listOf(
                frame.replace("T1", "T2"),
                frame.replace("C1", "C2"),
                frame.replace("UHUMAN", "UOTHER"),
                frame.replace("안녕", "<@UORCA>"),
                frame.replace("\"user\"", "\"bot_id\":\"B1\",\"user\""),
                frame.replace("app_mention", "message"),
            )
        ignored.forEach { assertTrue(handler.envelope(json.readTree(it))) }
        assertTrue(letters.isEmpty())
        healthy = false
        assertFalse(handler.envelope(json.readTree(frame)))
        healthy = true
        repeat(2) { assertTrue(handler.envelope(json.readTree(frame))) }
        assertEquals(SlackIncoming("planning", reply, root, "UHUMAN", "dot", "안녕 &"), letters.single())
    }

    @Test
    fun `재연결 때 두 번째 페이지가 실패하면 기준을 유지하고 추적한 스레드도 복구한다`() {
        var fail = true
        val workspace =
            workspace {
                val uri = it.requestURI
                when {
                    uri.path == "/conversations.replies" -> """{"ok":true,"messages":[${event()}]}"""
                    "cursor=next" !in uri.query -> """{"ok":true,"messages":[],"response_metadata":{"next_cursor":"next"}}"""
                    fail -> """{"ok":false,"error":"missing_scope"}"""
                    else -> """{"ok":true,"messages":[]}"""
                }
            }
        val scope = workspace.scope("dot", "C1")
        cursors.track(scope, "", root)
        cursors.track(scope, root, root)
        assertThrows<SlackFailure> { recovery(workspace).recover() }
        assertEquals(root, cursors.positions(scope)[""])
        assertTrue(cursors.positions(scope).getValue(root) > root)
        assertEquals(reply, letters.single().ts)
        fail = false
        recovery(workspace).recover()
        assertEquals(reply, letters.single().ts)
        assertTrue(cursors.positions(scope).values.all { it > root })
        assertNull(SlackPublisher(workspace).channelId("private"))
    }

    @Test
    fun `권한 오류가 난 스레드만 원래 커서부터 재시도하고 다음 채널과 스레드는 먼저 완료한다`() {
        var retry = false
        val local =
            workspace {
                val uri = it.requestURI
                val failedRange = "channel=C1" in uri.query && "ts=$root" in uri.query
                when {
                    failedRange && !retry -> """{"ok":false,"error":"missing_scope"}"""
                    failedRange && "oldest=$root" in uri.query -> """{"ok":true,"messages":[${event()}]}"""
                    retry -> """{"ok":false,"error":"unexpected_range"}"""
                    "channel=C2" in uri.query -> """{"ok":true,"messages":[${event().replace("C1", "C2")}]}"""
                    else -> """{"ok":true,"messages":[]}"""
                }
            }
        val channels = mapOf("planning" to "C1", "second-channel" to "C2")
        val workspace = SlackWorkspace("T1", channels, local.clients, cursors, "UORCA")
        val handler = recovery(workspace)
        val until = "1700000010.000000"
        val first = workspace.scope("dot", "C1")
        val second = workspace.scope("dot", "C2")
        cursors.track(first, "", root)
        cursors.track(first, root, root)
        cursors.track(first, reply, reply)
        cursors.track(second, "", root)
        assertEquals("missing_scope", assertThrows<SlackFailure> { handler.recover(until) }.reason)
        assertEquals(mapOf("" to until, root to root, reply to until), cursors.positions(first))
        assertEquals(until, cursors.positions(second)[""])
        assertEquals("second-channel", letters.single().channel)
        retry = true
        handler.recover(until)
        assertEquals(until, cursors.positions(first)[root])
        assertEquals(setOf("planning", "second-channel"), letters.map { it.channel }.toSet())
    }

    @Test
    fun `첫 채널의 참여자 조회가 거절돼도 다음 채널의 멘션을 복구한다`() {
        deniedChannel = "C1"
        val local =
            workspace {
                val channel = if ("channel=C1" in it.requestURI.query) "C1" else "C2"
                """{"ok":true,"messages":[${event().replace("C1", channel)}]}"""
            }
        val channels = mapOf("planning" to "C1", "second-channel" to "C2")
        val workspace = SlackWorkspace("T1", channels, local.clients, cursors, "UORCA")
        val handler = recovery(workspace)
        val until = "1700000010.000000"
        val first = workspace.scope("dot", "C1")
        val second = workspace.scope("dot", "C2")
        cursors.track(first, "", root)
        cursors.track(second, "", root)
        assertEquals("channel_not_found", assertThrows<SlackFailure> { handler.recover(until) }.reason)
        assertEquals(root, cursors.positions(first)[""])
        assertEquals(until, cursors.positions(second)[""])
        assertEquals("second-channel", letters.single().channel)
        deniedChannel = "C2"
        handler.recover(until)
        assertEquals(until, cursors.positions(first)[""])
        assertEquals(setOf("planning", "second-channel"), letters.map { it.channel }.toSet())
    }

    @Test
    fun `봇이 참여하지 않은 채널에서는 수신과 게시와 중계를 막고 복구 위치를 유지한다`() {
        members = """["UORCA"]"""
        val local = workspace { """{"ok":true,"messages":[${event()}]}""" }
        val workspace = SlackWorkspace("T1", local.channels, local.clients, cursors, "UORCA", setOf("planning"))
        val scope = workspace.scope("dot", "C1")
        cursors.track(scope, "", root)
        val handler = recovery(workspace)
        val frame = """{"type":"events_api","payload":{"team_id":"T1","event":${event()}}}"""
        assertTrue(handler.envelope(json.readTree(frame)))
        assertEquals("not_in_channel", assertThrows<SlackFailure> { handler.recover() }.reason)
        assertEquals(root, cursors.positions(scope)[""])
        assertTrue(letters.isEmpty())
        assertEquals("HELD", SlackPublisher(workspace).publish(post.copy(threadTs = null)).status)
        workspace.refreshRelay()
        assertNull(workspace.userId("mac/inbox"))
        members = """["UDOT","UORCA"]"""
        handler.recover()
        assertEquals(reply, letters.single().ts)
    }

    @Test
    fun `소켓의 404가 지속돼도 재접속과 별개로 채널과 스레드를 복구한다`() {
        val response = mockk<HttpResponse<String>>()
        every { response.statusCode() } returns 404
        val error = WebSocketHandshakeException(response)
        assertEquals("error=WebSocketHandshakeException status=404", slackDiagnostic(CompletionException(error)))
        assertEquals("error=IllegalArgumentException status=-", slackDiagnostic(IllegalArgumentException("wss://example/?ticket=test")))
        val client = mockk<HttpClient>()
        val builder = mockk<WebSocket.Builder>()
        every { client.newWebSocketBuilder() } returns builder
        every { builder.connectTimeout(any()) } returns builder
        every { builder.buildAsync(any(), any()) } returns CompletableFuture.failedFuture(error)
        var round = 0
        val local =
            workspace {
                val event = event().replace(reply, "170000000${round + 1}.000002")
                when {
                    round == 0 -> """{"ok":false,"error":"missing_scope"}"""
                    it.requestURI.path == "/conversations.history" && round == 1 -> """{"ok":true,"messages":[$event]}"""
                    it.requestURI.path == "/conversations.replies" && round == 2 -> """{"ok":true,"messages":[$event]}"""
                    else -> """{"ok":true,"messages":[]}"""
                }
            }
        val scope = local.scope("dot", "C1")
        cursors.track(scope, "", root)
        val connection = SlackConnection(api, client, recovery(local))
        assertEquals(listOf(10L, 20L, 40L, 80L, 160L, 300L, 300L), List(7) { connection.check() })
        connection.recover()
        assertEquals(root, cursors.positions(scope)[""])
        round = 1
        connection.recover()
        assertEquals("1700000002.000002", letters.single().ts)
        round = 2
        connection.recover()
        assertEquals(setOf("1700000002.000002", "1700000003.000002"), letters.map { it.ts }.toSet())
    }

    @Test
    fun `연결되면 한 번 대조하고 소켓이 끊기면 다음 접속 전에 복구한다`() {
        val local = workspace { """{"ok":true,"messages":[]}""" }
        val client = mockk<HttpClient>()
        val builder = mockk<WebSocket.Builder>()
        val socket = mockk<WebSocket>(relaxed = true)
        val listeners = mutableListOf<WebSocket.Listener>()
        every { client.newWebSocketBuilder() } returns builder
        every { builder.connectTimeout(any()) } returns builder
        every { builder.buildAsync(any(), capture(listeners)) } answers {
            listeners.last().onOpen(socket)
            CompletableFuture.completedFuture(socket)
        }
        val scope = local.scope("dot", "C1")
        cursors.track(scope, "", root)
        val connection = SlackConnection(api, client, recovery(local))
        connection.check()
        listeners
            .single()
            .onText(socket, """{"type":"hello"}""", true)
            ?.toCompletableFuture()
            ?.join()
        connection.recover()
        val completed = cursors.positions(scope).getValue("")
        assertTrue(completed > root)
        connection.recover()
        assertEquals(completed, cursors.positions(scope)[""])
        listeners.single().onClose(socket, 1001, "sensitive")
        connection.recover()
        assertTrue(cursors.positions(scope).getValue("") > completed)
        assertEquals(10L, connection.check())
        connection.check()
        assertEquals(20L, connection.check())
        connection.check()
        listeners
            .last()
            .onText(socket, """{"type":"hello"}""", true)
            ?.toCompletableFuture()
            ?.join()
        every { socket.sendPing(any()) } returns CompletableFuture.failedFuture(IllegalStateException("sensitive"))
        assertEquals(40L, connection.check())
        connection.recover()
        assertTrue(cursors.positions(scope).getValue("") > completed)
    }

    @Test
    fun `분할 소켓 메시지는 저장 후 확인하고 저장 실패 시 연결을 닫는다`() {
        val listener = SlackListener(recovery(workspace { "" }))
        val socket = mockk<WebSocket>(relaxUnitFun = true)
        val frames = ConcurrentLinkedQueue<String>()
        every { socket.sendText(any(), true) } answers {
            assertTrue(letters.isNotEmpty())
            frames.add(firstArg<CharSequence>().toString())
            CompletableFuture.completedFuture(socket)
        }
        listener.onOpen(socket)
        val frame = """{"type":"events_api","envelope_id":"env","payload":{"team_id":"T1","event":${event()}}}"""
        listener.onText(socket, frame.take(16), false)
        assertTrue(frames.isEmpty())
        listener.onText(socket, frame.drop(16), true)?.toCompletableFuture()?.join()
        assertEquals("""{"envelope_id":"env"}""", frames.single())
        healthy = false
        listener.onText(socket, frame.replace("env\"", "retry\""), true)?.toCompletableFuture()?.join()
        assertFalse(listener.healthy())
        assertEquals(1, frames.size)
    }

    @Test
    fun `Orca 참여를 확인하기 전에는 위임 대상을 제공하지 않는다`() {
        val local = workspace { "" }

        fun relay(user: String) = SlackWorkspace("T1", local.channels, local.clients, cursors, user, setOf("planning"))
        val eligible = relay("UORCA")
        assertNull(eligible.userId("mac/inbox"))
        eligible.refreshRelay()
        assertEquals("UORCA", eligible.userId("mac/inbox"))
        val absent = relay("UOTHER")
        absent.refreshRelay()
        assertNull(absent.userId("mac/inbox"))
        assertEquals("UDOT", absent.userId("dot"))
    }

    private class Positions : SlackCursorStore {
        private val ids = mutableMapOf<UUID, UUID>()

        override fun dispatchId(post: UUID) = ids.getOrPut(post) { UUID.randomUUID() }

        private val data = mutableMapOf<Pair<String, String>, String>()

        override fun track(
            scope: String,
            thread: String,
            since: String,
        ) {
            data.putIfAbsent(scope to thread, since)
        }

        override fun positions(scope: String) = data.filterKeys { it.first == scope }.mapKeys { it.key.second }

        override fun advance(
            scope: String,
            thread: String,
            until: String,
        ) {
            data[scope to thread] = until
        }
    }
}

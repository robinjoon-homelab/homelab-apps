package xyz.robinjoon.mailbox.delivery.adapter.outbound.slack

import org.slf4j.LoggerFactory
import org.springframework.context.SmartLifecycle
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal class SlackSockets(
    private val workspace: SlackWorkspace,
    private val client: HttpClient,
    private val recoveries: Map<String, SlackRecovery>,
) : SmartLifecycle {
    private val log = LoggerFactory.getLogger(javaClass)
    private val sockets = java.util.concurrent.ConcurrentHashMap<String, SlackListener>()
    private val executor = Executors.newScheduledThreadPool(6)

    @Volatile private var running = false

    override fun start() {
        if (running) return
        workspace.initialize()
        running = true
        if (recoveries.isNotEmpty()) executor.scheduleWithFixedDelay(workspace::refreshRelay, 0, 60, TimeUnit.SECONDS)
        recoveries.forEach { (agent, recovery) ->
            executor.scheduleWithFixedDelay({ connect(agent, recovery) }, 0, 10, TimeUnit.SECONDS)
        }
    }

    private fun connect(
        agent: String,
        recovery: SlackRecovery,
    ) {
        runCatching {
            val previous = sockets[agent]
            if (previous != null && previous.healthy()) return
            previous?.abort()
            val url =
                workspace.clients
                    .getValue(agent)
                    .call("apps.connections.open")
                    .path("url")
                    .asString("")
            val uri = URI.create(url)
            require(uri.scheme == "wss" && uri.host.endsWith(".slack.com") && uri.userInfo == null)
            val listener = SlackListener(recovery)
            client
                .newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .buildAsync(uri, listener)
                .join()
            sockets[agent] = listener
            if (running) executor.execute { recover(agent, listener, recovery, workspace.nowTs()) } else listener.abort()
        }.onFailure { failure ->
            log.warn("Slack 연결 재시도 agent={} error={}", agent, failure.javaClass.simpleName)
        }
    }

    private fun recover(
        agent: String,
        listener: SlackListener,
        recovery: SlackRecovery,
        until: String,
    ) {
        if (!running || listener !== sockets[agent]) return
        runCatching { recovery.recover(until) }.onFailure { failure ->
            log.warn("Slack 이력 복구 재시도 agent={} error={}", agent, failure.javaClass.simpleName)
            val wait = (failure as? SlackFailure)?.waitSeconds ?: 60
            if (running) executor.schedule({ recover(agent, listener, recovery, until) }, wait, TimeUnit.SECONDS)
        }
    }

    override fun isRunning() = running

    override fun stop() {
        running = false
        executor.shutdownNow()
        sockets.values.forEach { it.abort() }
    }
}

internal class SlackListener(
    private val recovery: SlackRecovery,
) : WebSocket.Listener {
    private val buffer = StringBuilder()
    private val json = JsonMapper.shared()

    @Volatile private var socket: WebSocket? = null

    @Volatile private var lastSeen = System.nanoTime()

    override fun onOpen(webSocket: WebSocket) {
        socket = webSocket
        webSocket.request(1)
    }

    override fun onPong(
        webSocket: WebSocket,
        message: ByteBuffer,
    ): CompletionStage<*>? {
        lastSeen = System.nanoTime()
        webSocket.request(1)
        return null
    }

    fun healthy(): Boolean {
        val current = socket ?: return false
        if (current.isInputClosed || current.isOutputClosed) return false
        if (System.nanoTime() - lastSeen > TimeUnit.SECONDS.toNanos(45)) return false
        current.sendPing(ByteBuffer.allocate(0)).orTimeout(5, TimeUnit.SECONDS).join()
        return true
    }

    fun abort() {
        socket?.abort()
        socket = null
    }

    override fun onText(
        webSocket: WebSocket,
        data: CharSequence,
        last: Boolean,
    ): CompletionStage<*>? {
        lastSeen = System.nanoTime()
        buffer.append(data)
        if (!last) {
            webSocket.request(1)
            return null
        }
        val text = buffer.toString()
        buffer.clear()
        return CompletableFuture.runAsync { process(webSocket, text) }.whenComplete { _, error ->
            if (error == null) webSocket.request(1) else abort()
        }
    }

    private fun process(
        webSocket: WebSocket,
        text: String,
    ) {
        val frame = json.readTree(text)
        if (frame.path("type").asString("") == "disconnect") return abort()
        val envelope = frame.path("envelope_id").asString("")
        if (envelope.isEmpty()) return
        if (!recovery.envelope(frame)) return abort()
        val ack = json.writeValueAsString(mapOf("envelope_id" to envelope))
        webSocket.sendText(ack, true).orTimeout(3, TimeUnit.SECONDS).join()
    }

    override fun onError(
        webSocket: WebSocket,
        error: Throwable,
    ) = abort()
}

package xyz.robinjoon.mailbox.delivery.adapter.outbound.slack

import org.slf4j.LoggerFactory
import org.springframework.context.SmartLifecycle
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.net.http.WebSocketHandshakeException
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.CompletionStage
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal class SlackSockets(
    private val workspace: SlackWorkspace,
    client: HttpClient,
    recoveries: Map<String, SlackRecovery>,
) : SmartLifecycle {
    private val connections =
        recoveries.map { (agent, recovery) ->
            SlackConnection(workspace.clients.getValue(agent), client, recovery)
        }
    private val executor = Executors.newScheduledThreadPool(7)

    @Volatile private var running = false

    override fun start() {
        if (running) return
        workspace.refresh()
        running = true
        if (connections.isNotEmpty()) executor.scheduleWithFixedDelay(::refresh, 60, 60, TimeUnit.SECONDS)
        connections.forEach { connection ->
            executor.scheduleWithFixedDelay(connection::recover, 0, 60, TimeUnit.SECONDS)
            executor.execute { checkConnection(connection) }
        }
    }

    private fun refresh() {
        runCatching { workspace.refresh() }.onFailure { reportSlackFailure("채널 갱신", it) }
    }

    private fun checkConnection(connection: SlackConnection) {
        if (!running) return
        val delay = connection.check()
        if (running) executor.schedule({ checkConnection(connection) }, delay, TimeUnit.SECONDS) else connection.close()
    }

    override fun isRunning() = running

    override fun stop() {
        running = false
        executor.shutdownNow()
        connections.forEach { it.close() }
    }
}

internal class SlackConnection(
    private val api: SlackApi,
    private val client: HttpClient,
    private val recovery: SlackRecovery,
) {
    @Volatile private var listener: SlackListener? = null
    private var recovered: SlackListener? = null
    private var recoveredChannels = emptySet<String>()
    private var backoff = 10L
    private var connectedAt = 0L

    fun check(): Long =
        runCatching {
            val current = listener
            if (current == null) {
                connect()
            } else {
                check(current.healthy())
                if (current.ready() && System.nanoTime() - connectedAt >= TimeUnit.MINUTES.toNanos(1)) backoff = 10
            }
            10L
        }.getOrElse { failure ->
            close()
            reportSlackFailure("연결", failure)
            val delay = maxOf(backoff, (failure as? SlackFailure)?.waitSeconds ?: 0L)
            backoff = minOf(300L, backoff * 2)
            delay
        }

    private fun connect() {
        val uri = URI.create(api.call("apps.connections.open").path("url").asString(""))
        require(uri.scheme == "wss" && uri.host.endsWith(".slack.com") && uri.userInfo == null)
        val next = SlackListener(recovery)
        listener = next
        client
            .newWebSocketBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .buildAsync(uri, next)
            .join()
        connectedAt = System.nanoTime()
    }

    fun recover() {
        // 연결 전이나 교체 중에 끝난 조회는 새 연결의 공백을 덮지 못한다.
        val current = listener?.takeIf { it.ready() }
        val channels = recovery.channels()
        if (current != null && current === recovered && channels == recoveredChannels) return
        runCatching { recovery.recover() }
            .onSuccess {
                recovered = current
                recoveredChannels = channels
            }.onFailure { reportSlackFailure("이력 복구", it) }
    }

    fun close() {
        listener?.abort()
        listener = null
    }
}

private val socketLog = LoggerFactory.getLogger(SlackSockets::class.java)

internal tailrec fun slackDiagnostic(error: Throwable): String {
    if (error is CompletionException && error.cause != null) return slackDiagnostic(requireNotNull(error.cause))
    val cause = error
    val status = (cause as? WebSocketHandshakeException)?.response?.statusCode() ?: (cause as? SlackFailure)?.status
    return "error=${cause.javaClass.simpleName} status=${status ?: "-"}"
}

internal fun reportSlackFailure(
    operation: String,
    error: Throwable,
) {
    socketLog.warn("Slack {} 실패 {}", operation, slackDiagnostic(error))
}

internal class SlackListener(
    private val recovery: SlackRecovery,
) : WebSocket.Listener {
    private val buffer = StringBuilder()
    private val json = JsonMapper.shared()

    @Volatile private var socket: WebSocket? = null

    @Volatile private var lastSeen = System.nanoTime()

    @Volatile private var hello = false

    fun ready(): Boolean = hello && active()

    private fun active(): Boolean {
        val current = socket ?: return false
        return !current.isInputClosed && !current.isOutputClosed && System.nanoTime() - lastSeen <= TimeUnit.SECONDS.toNanos(45)
    }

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
        if (!ready()) return false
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
            if (error == null) webSocket.request(1) else onError(webSocket, error)
        }
    }

    private fun process(
        webSocket: WebSocket,
        text: String,
    ) {
        val frame = json.readTree(text)
        when (frame.path("type").asString("")) {
            "hello" -> {
                hello = true
                socketLog.info("Slack 소켓 연결 완료")
                return
            }

            "disconnect" -> {
                return abort()
            }
        }
        val envelope = frame.path("envelope_id").asString("")
        if (envelope.isEmpty()) return
        if (!recovery.envelope(frame)) return abort()
        val ack = json.writeValueAsString(mapOf("envelope_id" to envelope))
        webSocket.sendText(ack, true).orTimeout(3, TimeUnit.SECONDS).join()
    }

    override fun onError(
        webSocket: WebSocket,
        error: Throwable,
    ) {
        reportSlackFailure("소켓", error)
        abort()
    }

    override fun onClose(
        webSocket: WebSocket,
        statusCode: Int,
        reason: String,
    ): CompletionStage<*>? {
        socketLog.warn("Slack 소켓 종료 status={}", statusCode)
        abort()
        return null
    }
}

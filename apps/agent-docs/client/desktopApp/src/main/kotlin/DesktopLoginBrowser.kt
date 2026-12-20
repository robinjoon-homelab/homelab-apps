package xyz.robinjoon.agentdocs.client

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.awt.Desktop
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal class DesktopLoginBrowser(
    private val openBrowser: (URI) -> Unit = { Desktop.getDesktop().browse(it) },
    private val focusWindow: () -> Unit,
) : LoginBrowser {
    override suspend fun authenticate(prepare: suspend (String) -> String): String {
        val listener = try {
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        } catch (_: IOException) {
            error("로그인 응답을 받을 수 없습니다.")
        }
        val host = "127.0.0.1:${listener.address.port}"
        val redirect = "http://$host/oauth/callback"
        val response = CompletableDeferred<String>()
        try {
            // 시작 전에 취소되면 stop(0)이 바인딩한 포트를 해제하지 않는다.
            listener.start()
            val request = LoginRedirect(redirect, prepare(redirect))
            listener.createContext("/") { exchange ->
                exchange.use {
                    val callback = "http://$host${it.requestURI}"
                    val valid = it.requestMethod == "GET" && it.requestHeaders["Host"] == listOf(host) &&
                        request.accepts(callback)
                    try {
                        it.reply(valid)
                    } catch (_: IOException) {
                        // 사용자가 응답 페이지를 닫아도 이미 받은 콜백은 전달한다.
                    }
                    if (valid) response.complete(callback)
                }
            }
            runInterruptible(Dispatchers.IO) { launch(request.authorization) }
            return response.await()
        } finally {
            listener.stop(0)
            response.cancel()
            focusWindow()
        }
    }

    private fun launch(url: URI) {
        try {
            openBrowser(url)
        } catch (_: IOException) {
            error("기본 브라우저를 열 수 없습니다.")
        } catch (_: RuntimeException) {
            error("기본 브라우저를 열 수 없습니다.")
        }
    }

    private fun HttpExchange.reply(valid: Boolean) {
        val message = if (valid) "Agent Docs 앱으로 돌아가세요. 이 탭은 닫아도 됩니다." else "잘못된 요청입니다."
        val body = message.toByteArray()
        responseHeaders.set("Content-Type", "text/plain; charset=utf-8")
        responseHeaders.set("Cache-Control", "no-store")
        responseHeaders.set("Referrer-Policy", "no-referrer")
        sendResponseHeaders(if (valid) 200 else 400, body.size.toLong())
        responseBody.use { it.write(body) }
    }
}

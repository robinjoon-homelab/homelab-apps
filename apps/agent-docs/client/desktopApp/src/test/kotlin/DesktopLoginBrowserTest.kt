package xyz.robinjoon.agentdocs.client

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

class DesktopLoginBrowserTest {
    private val state = "s".repeat(43)
    private val code = "c".repeat(43)
    private val authorization = "https://example.test/oauth2/authorization/github?state=$state"

    @Test
    fun onlyExactLoopbackRequestsFinishLogin() = runBlocking {
        for (field in listOf("code=$code", "error=access_denied", "error=not_allowed", "error=failed")) {
            lateinit var address: URI
            var focused = false
            val query = "?state=$state&$field"
            val browser = DesktopLoginBrowser(
                openBrowser = {
                    assertEquals(authorization, it.toString())
                    val target = address.rawPath + query
                    assertRejected(request(address, target, "localhost:${address.port}"))
                    assertRejected(request(address, target, "example.test"))
                    assertRejected(request(address, target, "${address.authority}\r\nHost: example.test"))
                    assertRejected(request(address, "$address$query"))
                    assertRejected(request(address, target, method = "POST"))
                    assertRejected(request(address, "/other$query"))
                    assertRejected(request(address, "/oauth/%63allback$query"))
                    assertRejected(request(address, target.replace(state, "t".repeat(43))))
                    assertRejected(request(address, "$target&code=$code"))
                    val reply = request(address, target)
                    assertTrue(reply.startsWith("HTTP/1.1 200"))
                    assertFalse(reply.contains(state) || reply.contains(code))
                },
                focusWindow = { focused = true },
            )
            val result = withTimeout(10_000) {
                browser.authenticate {
                    address = URI(it)
                    assertEquals("http://127.0.0.1:${address.port}/oauth/callback", it)
                    assertTrue(address.port in 1..65535)
                    authorization
                }
            }
            assertEquals("$address$query", result)
            assertTrue(focused)
            assertClosed(address)
        }
    }

    @Test
    fun cancellingWithAnIncompleteRequestClosesTheListener() = runBlocking {
        val started = CompletableDeferred<Unit>()
        lateinit var address: URI
        val browser = DesktopLoginBrowser(openBrowser = { started.complete(Unit) }, focusWindow = {})
        val pending = async {
            browser.authenticate { address = URI(it); authorization }
        }
        withTimeout(5_000) { started.await() }
        Socket(address.host, address.port).use {
            it.getOutputStream().write("GET /".toByteArray())
            withTimeout(2_000) { pending.cancelAndJoin() }
        }
        assertClosed(address)
    }

    @Test
    fun timeoutDuringPreparationAndBrowserFailureReleaseTheBoundPort() = runBlocking {
        lateinit var address: URI
        val browser = DesktopLoginBrowser(openBrowser = { throw IOException(it.toString()) }, focusWindow = {})
        withTimeoutOrNull(200) {
            browser.authenticate { address = URI(it); awaitCancellation() }
        }
        assertClosed(address)
        val failure = assertFailsWith<IllegalStateException> {
            browser.authenticate { address = URI(it); authorization }
        }
        assertFalse(failure.message.orEmpty().contains(state))
        assertClosed(address)
    }

    private fun assertRejected(response: String) {
        assertTrue(response.startsWith("HTTP/1.1 400"))
    }

    private fun request(address: URI, target: String, host: String = address.authority, method: String = "GET"): String =
        Socket(address.host, address.port).use {
            it.soTimeout = 2_000
            it.getOutputStream().write("$method $target HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
            it.getInputStream().bufferedReader().readText()
        }

    private fun assertClosed(address: URI) {
        assertFailsWith<IOException> {
            Socket().use { it.connect(InetSocketAddress(address.host, address.port), 500) }
        }
    }
}

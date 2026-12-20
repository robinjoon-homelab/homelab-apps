package xyz.robinjoon.agentdocs.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull

class AndroidLoginBrowserTest {
    private val state = "s".repeat(43)
    private val code = "c".repeat(43)
    private val authorization = "https://example.test/oauth2/authorization/github?state=$state"
    private val success = "$APP_CALLBACK?code=$code&state=$state"

    @Test
    fun validResultsReturnUnchangedAndOnlyOnce() = runTest {
        val browser = AndroidLoginBrowser { assertEquals(authorization, it) }
        for (field in listOf("code=$code", "error=access_denied", "error=not_allowed", "error=failed")) {
            val original = "$APP_CALLBACK?state=$state&$field"
            val waiting = async(start = CoroutineStart.UNDISPATCHED) {
                browser.authenticate {
                    assertEquals("xyz.robinjoon.agentdocs.client://oauth/callback", it)
                    authorization
                }
            }
            browser.onBrowserPause()
            browser.onCallback(original)
            browser.onCallback(success)
            browser.onBrowserReturn()
            assertEquals(original, waiting.await())
        }
    }

    @Test
    fun forgedOrStaleCallbacksCannotFinishANewAttempt() = runTest {
        val browser = AndroidLoginBrowser {}
        val old = async(start = CoroutineStart.UNDISPATCHED) { browser.authenticate { authorization } }
        old.cancelAndJoin()
        browser.onCallback(success)
        val next = "n".repeat(43)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            browser.authenticate { authorization.replace(state, next) }
        }
        val valid = success.replace(state, next)
        for (invalid in listOf(
            null, success, valid.replace("oauth/", "oauth:80/"), valid.replace("oauth/", "a@oauth/"),
            valid.replace("callback", "%63allback"), valid.replace("callback", "callback/"),
            valid.replace("oauth/", "other/"), valid.replace("xyz.", "evil."),
            valid.replace(code, "bad"), "$valid#fragment", "$valid&state=$next", "$valid&code=$code",
            valid.replace("code=$code", "error=unknown"), "$valid&extra=x",
        )) {
            browser.onBrowserPause()
            browser.onCallback(invalid)
            browser.onBrowserReturn()
        }
        assertFalse(waiting.isCompleted)
        browser.onCallback(valid)
        assertEquals(valid, waiting.await())
    }

    @Test
    fun returningWithoutCallbackCancelsAndPermitsRetry() = runTest {
        val browser = AndroidLoginBrowser {}
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            assertFailsWith<IllegalStateException> { browser.authenticate { authorization } }
        }
        browser.onBrowserPause()
        browser.onBrowserReturn()
        assertTrue(first.await().message.orEmpty().contains("취소"))
        assertEquals(null, withTimeoutOrNull(100) { browser.authenticate { authorization } })
    }

    @Test
    fun browserFailureDoesNotExposeTheAddress() = runTest {
        val browser = AndroidLoginBrowser { error(it) }
        val error = assertFailsWith<IllegalStateException> { browser.authenticate { authorization } }
        assertFalse(error.message.orEmpty().contains(state))
        assertFailsWith<IllegalStateException> { browser.authenticate { "javascript:alert(1)" } }
    }
}

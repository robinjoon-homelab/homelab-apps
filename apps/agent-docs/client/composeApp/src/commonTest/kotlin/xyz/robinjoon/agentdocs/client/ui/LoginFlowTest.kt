package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import xyz.robinjoon.agentdocs.client.LoginBrowser
import xyz.robinjoon.agentdocs.client.ui.login.LOGIN_TIMEOUT_MILLIS
import xyz.robinjoon.agentdocs.client.ui.login.LoginFlow
import xyz.robinjoon.agentdocs.client.ui.login.LoginStatus
import xyz.robinjoon.agentdocs.client.ui.login.loginFailure
import xyz.robinjoon.agentdocs.client.ui.login.serverProblem

private const val SERVER = "https://docs.example"
private const val REDIRECT = "http://127.0.0.1:50123/oauth/callback"

private class Attempt(val number: Int, val redirectUri: String) {
    val state = "state$number"
}

/** Store stand-in following the shared contract: it checks state and turns callback errors into messages. */
private class FakeAuth {
    val started = mutableListOf<Attempt>()
    val completed = mutableListOf<String>()
    val released = mutableListOf<Attempt>()
    var pending: Attempt? = null
    var signedIn = false
    var startFailure: Exception? = null
    var completeGate: CompletableDeferred<Unit>? = null

    suspend fun start(server: String, redirectUri: String): Attempt {
        startFailure?.let { throw it }
        check(server == SERVER)
        return Attempt(started.size + 1, redirectUri).also {
            started += it
            pending = it
        }
    }

    fun url(attempt: Attempt) = "$SERVER/oauth2/authorization/github?app=${attempt.state}"

    suspend fun complete(attempt: Attempt, callbackUri: String) {
        completeGate?.await()
        completed += callbackUri
        check(pending === attempt) { "로그인을 다시 시작하세요." }
        pending = null
        val query = callbackUri.substringAfter('?').split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
        require(callbackUri.startsWith(attempt.redirectUri + "?") && query["state"] == attempt.state) { "로그인 응답이 올바르지 않습니다." }
        when (query["error"]) {
            null -> signedIn = true
            "not_allowed" -> error("이 GitHub 계정은 허용 목록에 없고 초대도 받지 않았습니다. 소유자에게 스페이스 초대를 요청하세요.")
            "access_denied" -> error("GitHub 로그인을 취소했습니다.")
            else -> error("GitHub 로그인에 실패했습니다. 다시 시도하세요.")
        }
    }

    fun release(attempt: Attempt) {
        released += attempt
        if (pending === attempt) pending = null
    }
}

/** System browser stand-in: each call holds a "listener" open until it returns or is cancelled. */
private class FakeBrowser(private val redirectUri: String = REDIRECT) : LoginBrowser {
    val opened = mutableListOf<String>()
    val callbacks = mutableListOf<CompletableDeferred<String>>()
    var listening = 0
    var closed = 0

    override suspend fun authenticate(prepare: suspend (String) -> String): String {
        val callback = CompletableDeferred<String>().also { callbacks += it }
        listening++
        try {
            opened += prepare(redirectUri)
            return callback.await()
        } finally {
            listening--
            closed++
        }
    }

    fun answer(query: String, call: Int = callbacks.lastIndex) = callbacks[call].complete("$redirectUri?$query")
}

@OptIn(ExperimentalCoroutinesApi::class)
class LoginFlowTest {
    private class Setup(val auth: FakeAuth, val flow: LoginFlow<Attempt>) {
        var successes = 0
    }

    private fun TestScope.setup(browser: LoginBrowser?, auth: FakeAuth = FakeAuth()): Setup {
        lateinit var setup: Setup
        val flow = LoginFlow(
            scope = this,
            browser = browser,
            start = auth::start,
            authorizationUrl = auth::url,
            complete = auth::complete,
            release = { auth.release(it) },
            onSuccess = { setup.successes++ },
        )
        setup = Setup(auth, flow)
        return setup
    }

    @Test
    fun `one tap opens GitHub and a successful callback signs in`() = runTest {
        val browser = FakeBrowser()
        val s = setup(browser)
        s.flow.start(SERVER)
        runCurrent()
        assertEquals(LoginStatus.InBrowser, s.flow.status)
        assertEquals(listOf("$SERVER/oauth2/authorization/github?app=state1"), browser.opened)

        browser.answer("code=abc&state=state1")
        advanceUntilIdle()
        assertEquals(listOf("$REDIRECT?code=abc&state=state1"), s.auth.completed, "the whole callback goes to the store")
        assertTrue(s.auth.signedIn)
        assertEquals(1, s.successes)
        assertEquals(LoginStatus.Idle, s.flow.status)
        assertEquals(0, browser.listening)
        assertTrue(s.auth.released.isEmpty())
    }

    @Test
    fun `error callbacks are checked by the store, shown, and can be retried`() = runTest {
        val browser = FakeBrowser()
        val s = setup(browser)
        val expected = mapOf(
            "not_allowed" to "이 GitHub 계정은 허용 목록에 없고 초대도 받지 않았습니다. 소유자에게 스페이스 초대를 요청하세요.",
            "access_denied" to "GitHub 로그인을 취소했습니다. 다시 시도하세요.",
            "failed" to "GitHub 로그인에 실패했습니다. 다시 시도하세요.",
        )
        for ((error, message) in expected) {
            s.flow.start(SERVER)
            runCurrent()
            val state = s.auth.started.last().state
            browser.answer("error=$error&state=$state")
            advanceUntilIdle()
            assertEquals("$REDIRECT?error=$error&state=$state", s.auth.completed.last())
            assertEquals(LoginStatus.Failed(message), s.flow.status)
            assertFalse(s.auth.signedIn)
        }

        s.flow.start(SERVER)
        runCurrent()
        browser.answer("code=ok&state=${s.auth.started.last().state}")
        advanceUntilIdle()
        assertTrue(s.auth.signedIn)
        assertEquals(1, s.successes)
        assertEquals(0, browser.listening)
    }

    @Test
    fun `a callback with another attempt's state does not sign in`() = runTest {
        val browser = FakeBrowser()
        val s = setup(browser)
        s.flow.start(SERVER)
        runCurrent()
        browser.answer("code=abc&state=forged")
        advanceUntilIdle()

        assertEquals(LoginStatus.Failed("로그인 응답이 올바르지 않습니다. 다시 시도하세요."), s.flow.status)
        assertFalse(s.auth.signedIn)
        assertEquals(0, s.successes)
    }

    @Test
    fun `cancelling closes the browser wait, releases the attempt and keeps the screen`() = runTest {
        val browser = FakeBrowser()
        val s = setup(browser)
        s.flow.start(SERVER)
        runCurrent()
        assertEquals(1, browser.listening)

        s.flow.cancel()
        advanceUntilIdle()
        assertEquals(LoginStatus.Cancelled, s.flow.status)
        assertEquals(0, browser.listening, "the loopback listener is closed")
        assertEquals(s.auth.started, s.auth.released)
        assertEquals(null, s.auth.pending)

        browser.answer("code=late&state=state1")
        advanceUntilIdle()
        assertTrue(s.auth.completed.isEmpty(), "a late callback is dropped")
        assertFalse(s.auth.signedIn)
        assertEquals(0, s.successes)
    }

    @Test
    fun `a browser that answers after cancelling still cannot sign in`() = runTest {
        val auth = FakeAuth()
        val stubborn = LoginBrowser { prepare ->
            prepare(REDIRECT)
            withContext(NonCancellable) { delay(1_000) }
            "$REDIRECT?code=late&state=state1"
        }
        val s = setup(stubborn, auth)
        s.flow.start(SERVER)
        runCurrent()
        s.flow.cancel()
        advanceUntilIdle()

        assertTrue(auth.completed.isEmpty())
        assertFalse(auth.signedIn)
        assertEquals(auth.started, auth.released)
        assertEquals(LoginStatus.Cancelled, s.flow.status)
    }

    @Test
    fun `the time limit releases the attempt and offers a retry`() = runTest {
        val browser = FakeBrowser()
        val s = setup(browser)
        s.flow.start(SERVER)
        advanceTimeBy(LOGIN_TIMEOUT_MILLIS + 1)
        runCurrent()

        assertEquals(LoginStatus.Failed("10분 안에 브라우저 로그인이 끝나지 않았습니다. 다시 시도하세요."), s.flow.status)
        assertEquals(0, browser.listening)
        assertEquals(s.auth.started, s.auth.released)
    }

    @Test
    fun `a double tap opens the browser once`() = runTest {
        val browser = FakeBrowser()
        val s = setup(browser)
        s.flow.start(SERVER)
        s.flow.start(SERVER)
        runCurrent()
        s.flow.start(SERVER)
        runCurrent()

        assertEquals(1, s.auth.started.size)
        assertEquals(1, browser.opened.size)
        assertTrue(s.flow.busy)
    }

    @Test
    fun `cancel is ignored once the callback is with the store`() = runTest {
        val browser = FakeBrowser()
        val s = setup(browser)
        s.auth.completeGate = CompletableDeferred()
        s.flow.start(SERVER)
        runCurrent()
        browser.answer("code=abc&state=state1")
        runCurrent()
        assertEquals(LoginStatus.Completing, s.flow.status)

        s.flow.cancel()
        s.auth.completeGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(s.auth.signedIn)
        assertEquals(1, s.successes, "the screen follows the store, which signed in")
        assertEquals(LoginStatus.Idle, s.flow.status)
        assertTrue(s.auth.released.isEmpty())
    }

    @Test
    fun `a logout that dropped the attempt makes the late callback fail safely`() = runTest {
        val browser = FakeBrowser()
        val s = setup(browser)
        s.flow.start(SERVER)
        runCurrent()
        s.auth.pending = null // logout clears the pending attempt in the store
        browser.answer("code=abc&state=state1")
        advanceUntilIdle()

        assertEquals(LoginStatus.Failed("로그인을 다시 시작하세요."), s.flow.status)
        assertFalse(s.auth.signedIn)
        assertEquals(0, s.successes)
    }

    @Test
    fun `an old browser call answering after a new attempt started is ignored`() = runTest {
        val browser = FakeBrowser()
        val s = setup(browser)
        s.flow.start(SERVER)
        runCurrent()
        s.flow.cancel()
        advanceUntilIdle()
        s.flow.start(SERVER)
        runCurrent()

        browser.answer("code=old&state=state1", call = 0)
        runCurrent() // Not advanceUntilIdle: that would also run out the new attempt's time limit.
        assertTrue(s.auth.completed.isEmpty())
        assertEquals(LoginStatus.InBrowser, s.flow.status)

        browser.answer("code=new&state=state2", call = 1)
        runCurrent()
        assertEquals(listOf("$REDIRECT?code=new&state=state2"), s.auth.completed)
        assertTrue(s.auth.signedIn)
    }

    @Test
    fun `a platform asking for two addresses gets an error and nothing stays pending`() = runTest {
        val auth = FakeAuth()
        val twice = LoginBrowser { prepare ->
            prepare(REDIRECT)
            prepare(REDIRECT)
            "unused"
        }
        val s = setup(twice, auth)
        s.flow.start(SERVER)
        advanceUntilIdle()

        assertEquals(LoginStatus.Failed("로그인 주소는 한 번만 준비합니다. 다시 시도하세요."), s.flow.status)
        assertEquals(1, auth.started.size)
        assertEquals(auth.started, auth.released)
    }

    @Test
    fun `a failure to start closes the browser call and shows the reason`() = runTest {
        val browser = FakeBrowser()
        val auth = FakeAuth().apply { startFailure = IllegalStateException("인증 서버 주소가 다릅니다. 서버의 공개 주소를 사용하세요.") }
        val s = setup(browser, auth)
        s.flow.start(SERVER)
        advanceUntilIdle()

        assertEquals(LoginStatus.Failed("인증 서버 주소가 다릅니다. 서버의 공개 주소를 사용하세요."), s.flow.status)
        assertEquals(0, browser.listening)
        assertTrue(browser.opened.isEmpty())
        assertTrue(auth.released.isEmpty())
    }

    @Test
    fun `without a platform browser login explains itself`() = runTest {
        val s = setup(browser = null)
        s.flow.start(SERVER)
        assertIs<LoginStatus.Failed>(s.flow.status)
        assertTrue(s.auth.started.isEmpty())
    }

    @Test
    fun `messages and addresses`() {
        assertEquals("로그인하지 못했습니다. 잠시 후 다시 시도하세요.", loginFailure(null))
        assertEquals("서버 요청에 실패했습니다. (HTTP 500) 다시 시도하세요.", loginFailure("서버 요청에 실패했습니다. (HTTP 500)"))
        assertEquals("먼저 로그아웃하세요.", loginFailure("먼저 로그아웃하세요."))
        assertEquals(null, serverProblem(SERVER))
        assertEquals("서버 주소는 https://로 시작해야 합니다.", serverProblem("http://docs.example"))
        assertEquals(null, serverProblem("http://localhost:8080"))
        assertEquals("서버 주소를 입력하세요.", serverProblem(" "))
    }
}

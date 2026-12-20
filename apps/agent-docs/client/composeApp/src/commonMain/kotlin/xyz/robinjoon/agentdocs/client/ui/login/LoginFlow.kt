package xyz.robinjoon.agentdocs.client.ui.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import xyz.robinjoon.agentdocs.client.BrowserLogin
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.LoginBrowser

/**
 * Message for a failed login. The store's own messages are shown as written; one that tells the user nothing to
 * do gets a retry hint, as S-01 asks for on authentication errors.
 */
fun loginFailure(message: String?): String {
    val text = message?.trim().orEmpty()
    return when {
        text.isEmpty() -> "로그인하지 못했습니다. 잠시 후 다시 시도하세요."
        "세요" in text -> text
        else -> "$text 다시 시도하세요."
    }
}

/** How long the browser may take before the attempt is dropped. */
const val LOGIN_TIMEOUT_MILLIS = 10 * 60_000L

sealed interface LoginStatus {
    data object Idle : LoginStatus

    /** Asking the server for the GitHub authorization address. */
    data object Preparing : LoginStatus

    /** GitHub is open in the system browser; the app waits for it to come back. */
    data object InBrowser : LoginStatus

    /** The browser came back and the server checks the result. This step finishes even if the user leaves. */
    data object Completing : LoginStatus

    data class Failed(val message: String) : LoginStatus

    /** The user cancelled; the screen stays as it was. */
    data object Cancelled : LoginStatus
}

/**
 * One GitHub login at a time: the platform [browser] gets a return address and opens GitHub, and the store
 * checks the callback. Cancelling, the time limit or a failure releases the attempt so a late callback cannot
 * sign in. Once the callback is handed to the store the attempt is no longer cancellable, so the store and the
 * screen never disagree about whether the user is signed in.
 *
 * Generic over the store's login handle so tests need no server.
 */
class LoginFlow<L : Any>(
    private val scope: CoroutineScope,
    private val browser: LoginBrowser?,
    private val start: suspend (server: String, redirectUri: String) -> L,
    private val authorizationUrl: (L) -> String,
    private val complete: suspend (L, String) -> Unit,
    private val release: suspend (L) -> Unit,
    private val onSuccess: suspend () -> Unit,
    private val timeoutMillis: Long = LOGIN_TIMEOUT_MILLIS,
) {
    var status by mutableStateOf<LoginStatus>(LoginStatus.Idle)
        private set

    private var job: Job? = null

    val busy: Boolean
        get() = status == LoginStatus.Preparing || status == LoginStatus.InBrowser || status == LoginStatus.Completing

    /** Starts a login with [server]; ignored while one is running, so a double tap opens one browser. */
    fun start(server: String) {
        if (job?.isActive == true) return
        val platform = browser
        if (platform == null) {
            status = LoginStatus.Failed("이 기기에서는 시스템 브라우저로 로그인할 수 없습니다.")
            return
        }
        status = LoginStatus.Preparing
        job = scope.launch { attempt(platform, server) }
    }

    /** Stops waiting for the browser and releases the attempt. After the browser came back it lets it finish. */
    fun cancel() {
        if (status == LoginStatus.Completing) return
        val running = job?.takeIf { it.isActive } ?: return
        running.cancel()
        status = LoginStatus.Cancelled
    }

    private suspend fun attempt(platform: LoginBrowser, server: String) {
        var login: L? = null
        var handedOver = false
        try {
            val callback = withTimeout(timeoutMillis) {
                platform.authenticate { redirectUri ->
                    check(login == null) { "로그인 주소는 한 번만 준비합니다. 다시 시도하세요." }
                    val started = start(server, redirectUri)
                    login = started
                    status = LoginStatus.InBrowser
                    authorizationUrl(started)
                }
            }
            val started = checkNotNull(login) { "브라우저가 로그인 주소를 요청하지 않았습니다. 다시 시도하세요." }
            handedOver = true
            status = LoginStatus.Completing
            // A cancelled caller could miss that the store already signed in, so the result is always awaited.
            withContext(NonCancellable) { complete(started, callback) }
            withContext(NonCancellable) {
                try {
                    onSuccess()
                } catch (e: Exception) {
                    // Signed in; the screens reload on their own.
                }
            }
            status = LoginStatus.Idle
        } catch (e: TimeoutCancellationException) {
            status = LoginStatus.Failed("${timeoutMillis / 60_000}분 안에 브라우저 로그인이 끝나지 않았습니다. 다시 시도하세요.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = LoginStatus.Failed(loginFailure(e.message))
        } finally {
            val started = login
            if (started != null && !handedOver) {
                withContext(NonCancellable) {
                    try {
                        release(started)
                    } catch (_: Exception) {
                        // The store drops the attempt on the next login anyway.
                    }
                }
            }
        }
    }

    companion object {
        fun forStore(
            store: ClientStore,
            browser: LoginBrowser?,
            scope: CoroutineScope,
            onSuccess: suspend () -> Unit,
        ): LoginFlow<BrowserLogin> = LoginFlow(
            scope = scope,
            browser = browser,
            start = store::startLogin,
            authorizationUrl = BrowserLogin::authorizationUrl,
            complete = store::completeLogin,
            release = store::cancelLogin,
            onSuccess = onSuccess,
        )
    }
}

package xyz.robinjoon.agentdocs.client.ui.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.SessionRestore
import xyz.robinjoon.agentdocs.client.SessionUnlockRequired

/** Shown on the login screen when the saved login ran out before the app opened. */
const val EXPIRED_NOTICE = "로그인이 만료됐습니다. 다시 로그인하세요."

/** Shown when the login ended while the app was open: it ran out, or another window logged out or in. */
const val LOST_NOTICE = "로그인이 만료됐거나 다른 창에서 로그인 상태가 바뀌었습니다. 다시 로그인하세요."

/** Message for a saved-login check that could not finish; the login itself stays on the device. */
fun sessionCheckFailure(message: String?): String {
    val reason = message?.trim().orEmpty()
    return if (reason.isEmpty()) "저장된 로그인을 확인하지 못했습니다." else "저장된 로그인을 확인하지 못했습니다. $reason"
}

sealed interface SessionCheckStatus {
    /** Reading the saved login and asking the server about it. No document is shown yet. */
    data object Checking : SessionCheckStatus

    /** Waiting for the user to answer the system's own keychain prompt, the only place the password is typed. */
    data object Unlocking : SessionCheckStatus

    /** The server or the device's store failed for now; the saved login is kept for the next check. */
    data class Failed(val message: String) : SessionCheckStatus

    /**
     * The system keychain needs the user's permission before the saved login can be read. Nothing asks for it until
     * the user presses the button; [declined] is true after they cancelled or refused the system prompt. The saved
     * login stays on the device either way, so this is never treated as having no account.
     */
    data class Locked(val declined: Boolean = false) : SessionCheckStatus

    /** The check finished with [result], or the user went on to the login screen after a failure when null. */
    data class Ready(val result: SessionRestore?) : SessionCheckStatus
}

/**
 * Checks the saved login before any screen opens, so no document shows or gets written while the answer is out.
 * [apply] moves the screens to the restored account, or to the login screen without one, before they appear.
 *
 * [restore] must not show any system prompt: it runs on launch and on every retry. Only [unlockSaved] may ask the
 * system for permission, and it runs once per press of the unlock button, never by itself.
 */
class SessionCheck(
    private val scope: CoroutineScope,
    private val restore: suspend () -> SessionRestore,
    private val unlockSaved: suspend () -> SessionRestore = restore,
    private val apply: (SessionRestore) -> Unit,
) {
    var status by mutableStateOf<SessionCheckStatus>(SessionCheckStatus.Checking)
        private set

    private var job: Job? = null

    /** The user is on the login screen because the check failed, with the saved login still unchecked. */
    val skipped: Boolean get() = status == SessionCheckStatus.Ready(null)

    /** Checks now without any system prompt; ignored while a check runs and once a check has answered. */
    fun start() {
        val current = status
        if (current is SessionCheckStatus.Ready && current.result != null) return
        launchCheck(restore, SessionCheckStatus.Checking, declined = false)
    }

    /**
     * Asks the system once for permission to read the saved login, only after the keychain said it needs it.
     * A cancelled or refused prompt comes back to the same choice instead of asking again.
     */
    fun unlock() {
        if (status !is SessionCheckStatus.Locked) return
        launchCheck(unlockSaved, SessionCheckStatus.Unlocking, declined = true)
    }

    private fun launchCheck(check: suspend () -> SessionRestore, waiting: SessionCheckStatus, declined: Boolean) {
        if (job?.isActive == true) return
        status = waiting
        job = scope.launch {
            val result = try {
                check()
            } catch (e: CancellationException) {
                throw e
            } catch (_: SessionUnlockRequired) {
                status = SessionCheckStatus.Locked(declined)
                return@launch
            } catch (e: Exception) {
                status = SessionCheckStatus.Failed(sessionCheckFailure(e.message))
                return@launch
            }
            apply(result)
            status = SessionCheckStatus.Ready(result)
        }
    }

    /**
     * After a failed or locked check, opens the login screen. The saved login is not read, changed or deleted, and
     * is checked again next time unless a new login replaces it.
     */
    fun skip() {
        val current = status
        if (current is SessionCheckStatus.Failed || current is SessionCheckStatus.Locked) status = SessionCheckStatus.Ready(null)
    }

    /** A login finished since the check was skipped, so the unchecked one is no longer offered. */
    fun settle() {
        if (skipped) status = SessionCheckStatus.Ready(SessionRestore.NONE)
    }
}

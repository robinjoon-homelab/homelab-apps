package xyz.robinjoon.agentdocs.client

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.ui.InputGuard

/**
 * Connects platform lifecycle events to autosave. Create one per process and pass it to [App]. Call it on the
 * main thread: [requestClose] when the window is asked to close, [background] when the app leaves the screen
 * (Android `onPause`).
 *
 * A forced kill skips both, so input typed less than a second before one can still be lost.
 */
class AppLifecycle {
    private var host: Host? = null
    private var request: (() -> Unit)? = null
    private var attempt = 0

    /** A close is waiting for the open document to save. */
    internal var closing by mutableStateOf(false)
        private set

    /** The save failed, so the close was held back; the window and the input stay. */
    internal var held by mutableStateOf(false)
        private set

    /** Comments typed but not sent hold the close back until the user lets them go, like the web's leave warning. */
    internal var unsentHeld by mutableStateOf(false)
        private set

    /** The user let the unsent comments go for this close; asked again after the close is cancelled. */
    private var unsentAccepted = false

    /**
     * Saves pending input, waiting for a save already on its way, and calls [onSaved] only once everything
     * is saved. When saving fails [onSaved] is not called: the input stays on screen and the app explains why.
     * A second request while one is waiting replaces its callback.
     */
    fun requestClose(onSaved: () -> Unit) {
        if (closing || unsentHeld) {
            request = onSaved
            return
        }
        val current = host
        if (current != null && !unsentAccepted && current.unsent() > 0) {
            request = onSaved
            unsentHeld = true
            return
        }
        val guard = current?.guard?.invoke()
        if (current == null || guard == null) {
            unsentAccepted = false
            onSaved()
            return
        }
        request = onSaved
        closing = true
        held = false
        val mine = ++attempt
        current.scope.launch {
            val saved = try {
                guard.save()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (mine != attempt || !closing) return@launch // Cancelled or superseded meanwhile.
            closing = false
            val callback = request ?: return@launch
            if (saved) {
                request = null
                unsentAccepted = false
                callback()
            } else {
                held = true
            }
        }
    }

    /**
     * Goes back one visited screen for a window gesture such as a trackpad swipe, like a Mac browser. True when the
     * move started; it lands once open input is saved. False when there is nowhere to go, a dialog, menu or close
     * question is open, the login is not checked yet, or no app is attached. Call it on the main thread.
     */
    fun requestBack(): Boolean = requestHistory(forward = false)

    /** Goes forward again to the screen left with back; otherwise the same as [requestBack]. */
    fun requestForward(): Boolean = requestHistory(forward = true)

    private fun requestHistory(forward: Boolean): Boolean {
        if (closing || held || unsentHeld) return false
        return host?.history?.invoke(forward) ?: false
    }

    /** Starts saving pending input now instead of after the typing pause, without waiting for it. */
    fun background() {
        host?.guard?.invoke()?.startSave?.invoke()
    }

    /** Tries the held close again. */
    internal fun retryClose() {
        val callback = request ?: return
        held = false
        requestClose(callback)
    }

    /** Keeps the window open; a save already sent still finishes. */
    internal fun cancelClose() {
        attempt++
        request = null
        closing = false
        held = false
        unsentHeld = false
        unsentAccepted = false
    }

    /** Goes on closing although comments are unsent: open input is still saved first. */
    internal fun closeDespiteUnsent() {
        val callback = request ?: return
        unsentHeld = false
        request = null
        unsentAccepted = true
        requestClose(callback)
    }

    /** Closes although the input is not saved, after the user chose to discard it. */
    internal fun closeWithoutSaving() {
        val callback = request ?: return
        cancelClose()
        callback()
    }

    /**
     * Called by [App]: [guard] returns the open screen's unsaved input, if any, [unsent] how many comment boxes
     * hold text that was not sent, and [history] moves back or forward, saying whether it did.
     */
    internal fun attach(
        scope: CoroutineScope,
        unsent: () -> Int = { 0 },
        history: (forward: Boolean) -> Boolean = { false },
        guard: () -> InputGuard?,
    ): () -> Unit {
        val attached = Host(scope, guard, unsent, history)
        host = attached
        return {
            if (host === attached) host = null
            cancelClose()
        }
    }

    private class Host(
        val scope: CoroutineScope,
        val guard: () -> InputGuard?,
        val unsent: () -> Int,
        val history: (Boolean) -> Boolean,
    )
}

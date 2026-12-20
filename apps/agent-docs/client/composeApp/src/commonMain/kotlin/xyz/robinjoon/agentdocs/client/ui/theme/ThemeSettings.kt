package xyz.robinjoon.agentdocs.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withTimeoutOrNull
import xyz.robinjoon.agentdocs.client.ui.AppState

/**
 * Keeps the screen theme the user picked across launches, like the web's per-browser choice. SYSTEM is kept as a
 * choice of its own and follows the operating system.
 */
interface ThemeSettings {
    /** The saved choice, or null when there is none or it is unreadable. */
    suspend fun read(): ThemeMode?

    suspend fun write(mode: ThemeMode)
}

/** The theme file in the app's private data [directory]. */
internal expect fun themeSettings(directory: String): ThemeSettings

/** How long the first screen waits for the saved theme before it gives up and follows the system. */
internal const val THEME_READ_LIMIT_MILLIS = 1_000L

/**
 * Applies the saved theme to [state] before showing [content], then saves every change. A store that fails or
 * hangs only costs the saved choice: the app opens on the system theme and login goes on as usual.
 */
@Composable
internal fun SavedTheme(state: AppState, settings: ThemeSettings?, content: @Composable () -> Unit) {
    var ready by remember(state, settings) { mutableStateOf(settings == null) }
    if (settings != null) {
        LaunchedEffect(state, settings) {
            // Waits on a separate job: a blocking read that never returns must not hold the first screen.
            val reading = async(Dispatchers.Default) { attempt { settings.read() } }
            val saved = withTimeoutOrNull(THEME_READ_LIMIT_MILLIS) { reading.await() }
            reading.cancel()
            if (saved != null) state.themeMode = saved
            ready = true
            snapshotFlow { state.themeMode }.drop(1).collect { mode -> attempt { settings.write(mode) } }
        }
    }
    // Nothing shows for the few milliseconds of the read, so the first screen does not flash the other theme.
    if (ready) content()
}

private suspend fun <T> attempt(block: suspend () -> T): T? =
    try {
        block()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    }

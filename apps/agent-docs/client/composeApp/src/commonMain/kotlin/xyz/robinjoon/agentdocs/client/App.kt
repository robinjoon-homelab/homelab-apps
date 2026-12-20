package xyz.robinjoon.agentdocs.client

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import xyz.robinjoon.agentdocs.client.ui.AppRoot
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.SavedTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeSettings
import xyz.robinjoon.agentdocs.client.ui.theme.themeSettings

/**
 * Agent Docs app for Android and desktop. [directory] is the platform's private data directory, where the
 * store keeps the local sample space. The server login is kept on the device: the app first checks it and
 * opens on that account, on the login screen when it ran out, and on the local sample when there is none.
 *
 * Pass the [lifecycle] the platform calls on window close and on pause so the last input is saved first, and the
 * platform's [loginBrowser] for GitHub login in the system browser; without one, server login is unavailable.
 * The chosen screen theme is kept in [directory] too.
 */
@Composable
fun App(
    directory: String,
    lifecycle: AppLifecycle = remember { AppLifecycle() },
    loginBrowser: LoginBrowser? = null,
) {
    val store = remember(directory) { ClientStore(directory) }
    DisposableEffect(store) { onDispose { store.close() } }
    val theme = remember(directory) { themeSettings(directory) }
    AppContent(store, lifecycle, loginBrowser, theme, avatars = true)
}

/**
 * [App] on a given store; tests pass one whose saved login is made up, so the device's own is never read.
 * Without [theme] the theme starts on the system's each time, and only [avatars] lets people's GitHub pictures
 * load, so tests stay off the network.
 */
@Composable
internal fun AppContent(
    store: ClientStore,
    lifecycle: AppLifecycle = remember { AppLifecycle() },
    loginBrowser: LoginBrowser? = null,
    theme: ThemeSettings? = null,
    avatars: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val state = remember(store, lifecycle) { AppState(store, scope, lifecycle).also { it.avatarsEnabled = avatars } }
    state.loginBrowser = loginBrowser
    DisposableEffect(state) {
        val detach = lifecycle.attach(
            scope,
            guard = { state.inputGuard },
            unsent = { state.commentDrafts.count },
            history = { forward -> if (forward) state.historyForward() else state.historyBack() },
        )
        onDispose(detach)
    }
    SavedTheme(state, theme) {
        AgentDocsTheme(state.themeMode) { AppRoot(state) }
    }
}

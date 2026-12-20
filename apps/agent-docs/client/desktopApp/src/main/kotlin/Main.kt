package xyz.robinjoon.agentdocs.client

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Desktop
import java.io.File

fun main() {
    val directory = File(System.getProperty("user.home"), "Library/Application Support/Agent Docs")
    check(directory.isDirectory || directory.mkdirs()) { "Cannot open $directory" }
    val appLifecycle = AppLifecycle()
    application {
        val close = { appLifecycle.requestClose { exitApplication() } }
        Window(
            title = "Agent Docs",
            state = rememberWindowState(width = 1200.dp, height = 820.dp),
            onCloseRequest = close,
            onPreviewKeyEvent = {
                val closeWindow = it.type == KeyEventType.KeyDown && it.isMetaPressed && it.key == Key.W
                if (closeWindow) close()
                closeWindow
            },
        ) {
            DisposableEffect(window, appLifecycle) {
                val navigation = installSwipe(window.rootPane) { direction ->
                    if (!window.isFocused) return@installSwipe false
                    when (direction) {
                        HistoryDirection.BACK -> appLifecycle.requestBack()
                        HistoryDirection.FORWARD -> appLifecycle.requestForward()
                    }
                }
                onDispose { navigation?.close() }
            }
            val loginBrowser = remember(window) {
                DesktopLoginBrowser {
                    if (window.isDisplayable) {
                        if (Desktop.isDesktopSupported()) {
                            val desktop = Desktop.getDesktop()
                            if (desktop.isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) {
                                desktop.requestForeground(true)
                            }
                        }
                        window.toFront()
                        window.requestFocus()
                    }
                }
            }
            App(directory.absolutePath, appLifecycle, loginBrowser)
        }
    }
}

package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString

@Suppress("DEPRECATION")
@Composable
fun rememberCopyLink(): (String) -> Boolean {
    val clipboard = LocalClipboardManager.current
    return remember(clipboard) {
        { link ->
            try {
                clipboard.setText(AnnotatedString(link))
                true
            } catch (_: RuntimeException) {
                false
            }
        }
    }
}

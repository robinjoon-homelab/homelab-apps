@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.awt.LocalAwtWindow
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

@Composable
actual fun rememberNativeFiles(): NativeFiles {
    val owner = LocalAwtWindow.current
    return remember(owner) { DesktopFiles(owner as? Frame) }
}

private class DesktopFiles(private val owner: Frame?) : NativeFiles {
    override suspend fun pick(): NativeFile? {
        val file = choose() ?: return null
        return withContext(Dispatchers.IO) { readFile(file) }
    }

    private suspend fun choose(): Path? = suspendCancellableCoroutine { result ->
        EventQueue.invokeLater {
            if (!result.isActive) return@invokeLater
            try {
                val dialog = FileDialog(owner, "파일 선택", FileDialog.LOAD)
                result.invokeOnCancellation { EventQueue.invokeLater { dialog.dispose() } }
                try {
                    dialog.isVisible = true
                    result.resume(dialog.files.firstOrNull()?.toPath())
                } finally {
                    dialog.dispose()
                }
            } catch (failure: Exception) {
                result.resumeWithException(failure)
            }
        }
    }
}

internal suspend fun readFile(path: Path): NativeFile {
    require(Files.isRegularFile(path, NOFOLLOW_LINKS)) { "일반 파일을 선택하세요." }
    checkFileSize(Files.size(path))
    val name = safeFileName(path.fileName.toString())
    val bytes = Files.newInputStream(path, NOFOLLOW_LINKS).use { it.readAttachment() }
    return NativeFile(name, mediaType(name, Files.probeContentType(path)), bytes)
}

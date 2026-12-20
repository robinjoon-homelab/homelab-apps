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
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

@Composable
actual fun rememberNativeFiles(): NativeFiles {
    val owner = LocalAwtWindow.current
    return remember(owner) { DesktopFiles(owner as? Frame) }
}

private class DesktopFiles(private val owner: Frame?) : NativeFiles {
    override suspend fun pick(): NativeFile? {
        val file = choose("파일 선택") ?: return null
        return withContext(Dispatchers.IO) { readFile(file) }
    }

    override suspend fun pickFolder(): List<NativeFile>? {
        val folder = choose("폴더 선택", directory = true) ?: return null
        return withContext(Dispatchers.IO) { readFolder(folder) }
    }

    override suspend fun save(file: NativeFile): Boolean {
        val output = choose("다른 이름으로 저장", safeFileName(file.name.substringAfterLast('/'))) ?: return false
        withContext(Dispatchers.IO) { saveFile(output, file.bytes) }
        return true
    }

    private suspend fun choose(title: String, name: String? = null, directory: Boolean = false): Path? =
        suspendCancellableCoroutine { result ->
            EventQueue.invokeLater {
                if (!result.isActive) return@invokeLater
                val property = "apple.awt.fileDialogForDirectories"
                val previous = System.getProperty(property)
                try {
                    System.setProperty(property, directory.toString())
                    val mode = if (name == null) FileDialog.LOAD else FileDialog.SAVE
                    val dialog = FileDialog(owner, title, mode)
                    result.invokeOnCancellation { EventQueue.invokeLater { dialog.dispose() } }
                    try {
                        if (name != null) dialog.file = name
                        dialog.isVisible = true
                        result.resume(dialog.files.firstOrNull()?.toPath())
                    } finally {
                        dialog.dispose()
                    }
                } catch (failure: Exception) {
                    result.resumeWithException(failure)
                } finally {
                    if (previous == null) System.clearProperty(property) else System.setProperty(property, previous)
                }
            }
        }
}

internal suspend fun readFile(path: Path, name: String = safeFileName(path.fileName.toString()), folder: Boolean = false): NativeFile {
    require(Files.isRegularFile(path, NOFOLLOW_LINKS)) { "일반 파일을 선택하세요." }
    checkFileSize(Files.size(path), folder)
    val bytes = Files.newInputStream(path, NOFOLLOW_LINKS).use { it.readAttachment(folder) }
    return NativeFile(name, mediaType(name, Files.probeContentType(path)), bytes)
}

internal suspend fun readFolder(folder: Path): List<NativeFile> {
    require(Files.isDirectory(folder, NOFOLLOW_LINKS)) { "폴더를 선택하세요." }
    val batch = FileBatch(folder = true)
    Files.walk(folder).use { paths ->
        for (path in paths.iterator()) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (Files.isSymbolicLink(path) || Files.isDirectory(path, NOFOLLOW_LINKS)) continue
            val name = folder.relativize(path).joinToString("/") { safeFileName(it.toString()) }
            batch.add(readFile(path, name, folder = true))
        }
    }
    return batch.result()
}

internal suspend fun saveFile(destination: Path, bytes: ByteArray) {
    val temporary = Files.createTempFile(destination.toAbsolutePath().parent, ".agent-docs-", ".tmp")
    try {
        Files.write(temporary, bytes)
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        Files.move(temporary, destination, ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        Files.deleteIfExists(temporary)
    }
}

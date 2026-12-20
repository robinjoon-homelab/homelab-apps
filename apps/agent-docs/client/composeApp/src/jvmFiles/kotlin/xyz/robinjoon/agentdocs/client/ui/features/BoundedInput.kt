package xyz.robinjoon.agentdocs.client.ui.features

import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun InputStream.readAttachment(allowEmpty: Boolean = false): ByteArray {
    val context = currentCoroutineContext()
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        context.ensureActive()
        val count = read(buffer)
        if (count < 0) break
        checkFileSize(bytes.size().toLong() + count)
        bytes.write(buffer, 0, count)
    }
    checkFileSize(bytes.size().toLong(), allowEmpty)
    return bytes.toByteArray()
}

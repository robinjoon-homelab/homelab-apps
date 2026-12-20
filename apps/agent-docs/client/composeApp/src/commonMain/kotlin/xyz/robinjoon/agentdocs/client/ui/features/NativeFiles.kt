package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

data class NativeFile(val name: String, val mediaType: String, val bytes: ByteArray)

interface NativeFiles {
    suspend fun pick(): NativeFile?
    suspend fun pickFolder(): List<NativeFile>?
    suspend fun save(file: NativeFile): Boolean
}

@Composable
expect fun rememberNativeFiles(): NativeFiles

internal const val MAX_FILE_BYTES = 20 * 1024 * 1024

internal fun checkFileSize(size: Long, allowEmpty: Boolean = false) {
    require(allowEmpty || size > 0) { "빈 파일은 첨부할 수 없습니다." }
    require(size <= MAX_FILE_BYTES) { "20MiB 이하의 파일을 선택하세요." }
}

@Composable
expect fun Modifier.nativeFileInput(
    enabled: Boolean,
    onFile: (NativeFile) -> Unit,
    onError: (String) -> Unit,
): Modifier

internal class FileBatch(private val folder: Boolean = false) {
    private val files = mutableListOf<NativeFile>()
    private var remaining = 21 * 1024 * 1024

    fun add(file: NativeFile) {
        checkFileSize(file.bytes.size.toLong(), folder)
        require(file.bytes.size <= remaining) { "선택한 파일의 합계가 21MiB를 넘습니다." }
        remaining -= file.bytes.size
        files.add(file)
    }

    fun result(): List<NativeFile> = files.sortedBy { it.name }
}

internal fun safeFileName(name: String): String {
    require(name.isNotBlank() && name !in listOf(".", "..") && name.none { it == '/' || it == '\\' || it.isISOControl() }) {
        "파일 이름을 확인하세요."
    }
    return name
}

internal fun mediaType(name: String, detected: String?): String = when (name.substringAfterLast('.').lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "svg" -> "image/svg+xml"
    "pdf" -> "application/pdf"
    "md" -> "text/markdown"
    "csv" -> "text/csv"
    "excalidraw" -> "application/vnd.excalidraw+json"
    else -> detected?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
}

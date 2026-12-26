package xyz.robinjoon.agentdocs.client.ui.features

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
actual fun rememberNativeFiles(): NativeFiles {
    val resolver = LocalContext.current.contentResolver
    val picker = remember { Picker() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        picker.finish(if (it.resultCode == Activity.RESULT_OK) it.data?.data else null)
    }
    return remember(resolver, launcher) { AndroidFiles(resolver) { picker.select(it, launcher::launch) } }
}

private class Picker {
    private var pending: CompletableDeferred<Uri?>? = null

    fun finish(uri: Uri?) {
        val result = pending
        pending = null
        result?.complete(uri)
    }

    suspend fun select(intent: Intent, launch: (Intent) -> Unit): Uri? = withContext(Dispatchers.Main.immediate) {
        check(pending == null) { "열려 있는 파일 선택 창을 닫으세요." }
        val result = CompletableDeferred<Uri?>()
        pending = result
        try {
            launch(intent)
        } catch (failure: RuntimeException) {
            pending = null
            throw failure
        }
        // 취소된 선택 창의 결과를 다음 요청에 전달하지 않는다.
        result.await()?.also { require(it.scheme == ContentResolver.SCHEME_CONTENT) }
    }
}

private class AndroidFiles(
    private val resolver: ContentResolver,
    private val select: suspend (Intent) -> Uri?,
) : NativeFiles {
    override suspend fun pick(): NativeFile? {
        val uri = select(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE))
            ?: return null
        return withContext(Dispatchers.IO) {
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            read(uri, safeFileName(name ?: "file"))
        }
    }

    private suspend fun read(uri: Uri, name: String): NativeFile {
        val type = mediaType(name, resolver.getType(uri))
        val input = resolver.openInputStream(uri) ?: error("파일을 열 수 없습니다.")
        return NativeFile(name, type, input.use { it.readAttachment() })
    }
}

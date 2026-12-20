package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.features.*

internal class MediaSession(
    val state: AppState,
    val files: NativeFiles,
    val scope: CoroutineScope,
    document: ClientDocument,
    val pending: MediaPending,
) {
    var document by mutableStateOf(document)
    var insert by mutableStateOf<((EditorBlock) -> Unit)?>(null)
    var newDrawing by mutableStateOf(false)
    private val local = mutableMapOf<String, NativeFile>()
    private val waiting = mutableStateListOf<String>()
    val store get() = state.store

    private val template get() = document.summary.path.isEmpty() && document.version == 0L &&
        document.revision == 0L && document.id.startsWith("template-")

    fun awaitingSave(id: String): Boolean = id in waiting

    fun saved(document: ClientDocument) {
        this.document = document
        if (local.isEmpty() && waiting.isEmpty()) return
        for (block in document.blocks) {
            if (block.type != "image" && block.type != "drawing") continue
            val data = runCatching { block.mediaFields() }.getOrNull() ?: continue
            waiting.remove(data.field("assetId"))
            local.remove(data.field("svgAssetId"))
            local.remove(data.field("sceneAssetId"))
        }
    }

    fun run(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.message(error.message ?: "파일을 처리하지 못했습니다.")
            }
        }
    }

    suspend fun upload(file: NativeFile, drawing: Boolean = false): MediaAsset {
        val type = if (file.name.substringAfterLast('.').lowercase() in setOf("html", "htm")) "text/html" else file.mediaType
        val result = store.attachMedia(document, file.name, type, file.bytes)
        if (drawing) local[result.id] = file
        else if (!template && (result.mediaType.startsWith("image/") || result.mediaType == "text/html")) waiting.add(result.id)
        return result
    }

    suspend fun bytes(id: String) = local[id]?.bytes ?: store.mediaBytes(document.id.takeUnless { template }, id)
    suspend fun source(id: String, drawing: Boolean = false): String {
        if (drawing && template) return bytes(id).decodeToString()
        return local[id]?.bytes?.decodeToString() ?: store.mediaSource(document.id.takeUnless { template }, id)
    }

    fun choose(kind: String, wide: Boolean) {
        if (!document.canEdit || insert == null) return
        if (kind == "drawing") {
            if (wide) newDrawing = true else state.message("손그림 편집은 넓은 화면에서 할 수 있습니다.")
            return
        }
        run {
            val file = files.pick() ?: return@run
            if (kind == "mockup") {
                require(file.name.substringAfterLast('.').lowercase() in setOf("html", "htm") ||
                    file.mediaType == "text/html") { "HTML 파일을 선택해 주세요." }
            }
            if (kind == "image") require(file.mediaType.startsWith("image/")) { "이미지를 선택해 주세요." }
            attach(file)
        }
    }

    fun attach(file: NativeFile) = run {
        pending.track {
            val asset = upload(file)
            check(document.canEdit && insert != null) { "문서가 바뀌어 첨부하지 못했습니다." }
            insert?.invoke(mediaBlock(IdSource().next(), asset.id, asset.name, asset.mediaType))
        }
    }

    fun download(id: String, label: String) = run {
        val name = label.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }
            .takeUnless { it.isBlank() || it == "." || it == ".." } ?: "attachment"
        val content = bytes(id)
        val suggested = if (name == "image") {
            when (content.firstOrNull()?.toInt()?.and(255)) {
                137 -> "image.png"
                255 -> "image.jpg"
                71 -> "image.gif"
                82 -> "image.webp"
                60 -> "image.svg"
                else -> name
            }
        } else name
        files.save(NativeFile(suggested, "application/octet-stream", content))
    }
}

internal val CurrentMedia = compositionLocalOf<MediaSession?> { null }

@Composable
fun MediaContext(state: AppState, document: ClientDocument, content: @Composable () -> Unit) {
    MediaContext(state, document, remember(document.id) { MediaPending() }, content)
}

@Composable
fun MediaContext(state: AppState, document: ClientDocument, pending: MediaPending, content: @Composable () -> Unit) {
    key(state, document.id, document.summary.space, document.permission, pending) {
        val files = rememberNativeFiles()
        val scope = rememberCoroutineScope()
        val session = remember { MediaSession(state, files, scope, document, pending) }
        LaunchedEffect(document) { session.saved(document) }
        CompositionLocalProvider(CurrentMedia provides session) {
            Box(Modifier.nativeFileInput(document.canEdit && session.insert != null && !pending.drawing, session::attach, state::message)) {
                content()
            }
        }
    }
}

@Composable
fun rememberAssetDownload(): (String, String) -> Unit {
    val session = CurrentMedia.current
    return remember(session) {
        { href, name -> if (href.startsWith("asset:")) session?.download(href.removePrefix("asset:"), name) }
    }
}

@Composable
internal fun wideDrawing() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() >= 1024.dp }

@Composable
fun rememberMediaInsert(): (String) -> Unit {
    val session = CurrentMedia.current
    val wide = wideDrawing()
    return remember(session, wide) { { kind -> session?.choose(kind, wide) } }
}

@Composable
fun InsertMedia(onInsert: (EditorBlock) -> Unit) {
    val session = CurrentMedia.current ?: return
    if (!session.document.canEdit) return
    val latest by rememberUpdatedState(onInsert)
    DisposableEffect(session) {
        session.insert = { latest(it) }
        onDispose { session.insert = null }
    }
    if (session.newDrawing) MediaDrawing(session, null, null, { session.newDrawing = false }, onInsert)
}

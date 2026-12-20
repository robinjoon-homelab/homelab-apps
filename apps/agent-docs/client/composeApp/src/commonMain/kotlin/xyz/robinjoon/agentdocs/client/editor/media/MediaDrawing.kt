package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonObject
import xyz.robinjoon.agentdocs.client.editor.*
import xyz.robinjoon.agentdocs.client.ui.features.NativeFile

private fun MediaDrawingScene.file() =
    NativeFile("drawing.excalidraw", "application/vnd.excalidraw+json", source().encodeToByteArray())

@Composable
internal fun MediaDrawing(
    session: MediaSession,
    block: EditorBlock?,
    fields: JsonObject?,
    close: () -> Unit,
    apply: (EditorBlock) -> Unit,
) {
    DisposableEffect(session) {
        session.pending.drawing = true
        onDispose { session.pending.drawing = false }
    }
    var editor by remember { mutableStateOf<MediaCanvasState?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(block)
    val submit by rememberUpdatedState(apply)
    val wide = wideDrawing()
    val dismiss = { if (!saving) { if (editor?.dirty != true) close() else confirm = true } }
    LaunchedEffect(fields?.field("sceneAssetId")) {
        try {
            val source = fields?.let { session.source(it.field("sceneAssetId"), drawing = true) }
            editor = withContext(Dispatchers.Default) {
                MediaCanvasState(if (source == null) MediaDrawingScene() else MediaDrawingScene(source))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = "그림 원본을 불러오지 못했습니다."
        }
    }
    Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(0.94f)) {
            Column(Modifier.padding(16.dp)) {
                val drawing = editor
                val current = drawing?.scene
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Text("손그림", style = MaterialTheme.typography.titleLarge)
                    TextButton(enabled = drawing?.canUndo == true && !saving, onClick = { drawing?.undo() }) { Text("실행 취소") }
                    TextButton(enabled = drawing?.canRedo == true && !saving, onClick = { drawing?.redo() }) { Text("다시 실행") }
                    TextButton(enabled = current != null, onClick = {
                        current?.let { session.run { session.files.save(it.file()) } }
                    }) { Text("장면 파일로 내려받기") }
                    TextButton(enabled = !saving, onClick = dismiss) { Text("닫기") }
                    Button(
                        enabled = current != null && !saving && wide && editor?.dirty == true,
                        onClick = {
                            if (current == null || saving) return@Button
                            saving = true
                            scope.launch {
                                try {
                                    val source = session.upload(current.file(), drawing = true)
                                    val svg = session.upload(NativeFile("drawing.svg", "image/svg+xml", current.picture().encodeToByteArray()), drawing = true)
                                    check(source.mediaType == "application/vnd.excalidraw+json" && svg.mediaType == "image/svg+xml")
                                    val previous = latest
                                    submit(previous?.changeMedia("svgAssetId" to svg.id, "sceneAssetId" to source.id)
                                        ?: drawingBlock(IdSource().next(), svg.id, source.id, ""))
                                    close()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    failure = "그림을 저장하지 못했습니다. 그림은 이 창에 남아 있습니다."
                                } finally {
                                    saving = false
                                }
                            }
                        },
                    ) { Text(if (saving) "저장 중…" else "저장") }
                }
                if (!wide) Text("화면 폭이 1023px 이하라 지금은 편집하고 저장할 수 없습니다.")
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (drawing != null) MediaCanvas(drawing, wide && !saving)
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        text = { Text("저장하지 않은 그림을 버리고 닫을까요?") },
        confirmButton = { TextButton(onClick = close) { Text("버리기") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("취소") } },
    )
}


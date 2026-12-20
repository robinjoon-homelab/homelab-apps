package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.robinjoon.agentdocs.client.editor.EditorBlock
import xyz.robinjoon.agentdocs.client.editor.changeMedia

@Composable
internal fun MediaMockup(session: MediaSession, asset: String, block: EditorBlock, edit: ((EditorBlock) -> Unit)?) {
    var mobile by remember { mutableStateOf(false) }
    var showSource by remember { mutableStateOf(false) }
    var source by remember(asset) { mutableStateOf<String?>(null) }
    var page by remember(asset) { mutableStateOf<HtmlBox?>(null) }
    var error by remember(asset) { mutableStateOf<String?>(null) }
    var replacing by remember(asset) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(block)
    val currentAsset by rememberUpdatedState(asset)
    val currentEdit by rememberUpdatedState(edit)
    val waiting = session.awaitingSave(asset)
    LaunchedEffect(asset, waiting) {
        if (waiting) return@LaunchedEffect
        try {
            val raw = session.source(asset)
            page = withContext(Dispatchers.Default) { parseMediaHtml(raw) }
            source = raw
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "HTML 원문을 읽지 못했습니다."
        }
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PreviewTab("데스크톱", !mobile) { mobile = false }
        PreviewTab("모바일", mobile) { mobile = true }
        PreviewTab("HTML 원문", showSource) { showSource = !showSource }
        TextButton(onClick = { session.download(asset,"mockup.html") }, enabled = !waiting) {
            Text("원본 내려받기",fontSize = 12.sp)
        }
        if (edit != null) {
            TextButton(enabled = !replacing, onClick = {
                scope.launch {
                    replacing = true
                    try {
                        val file = session.files.pick() ?: return@launch
                        require(file.name.substringAfterLast('.').lowercase() in setOf("html", "htm") ||
                            file.mediaType == "text/html") { "HTML 파일을 선택해 주세요." }
                        session.pending.track {
                            val uploaded = session.upload(file.copy(mediaType = "text/html"))
                            require(uploaded.mediaType == "text/html") { "HTML 파일을 선택해 주세요." }
                            check(currentAsset == asset && latest.id == block.id) { "시안이 바뀌었습니다. 다시 읽어 주세요." }
                            currentEdit?.invoke(latest.changeMedia("assetId" to uploaded.id))
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        session.state.message(failure.message ?: "시안을 교체하지 못했습니다.")
                    } finally {
                        replacing = false
                    }
                }
            }) { Text(if (replacing) "교체 중…" else "시안 교체", fontSize = 12.sp) }
        }
    }
    val raw = source
    if (raw == null) {
        Text(error ?: if (waiting) "문서 저장 후 시안을 불러옵니다." else "시안 불러오는 중…")
        return
    }
    val frame = if (mobile) Modifier.horizontalScroll(rememberScrollState()).width(375.dp) else Modifier.widthIn(max = 1024.dp).fillMaxWidth()
    Text("정적 미리보기 · 스크립트, 링크 이동, 외부 이미지와 웹 폰트는 차단됩니다. 일부 CSS는 다르게 보일 수 있습니다.",
        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SelectionContainer {
        Column(frame.height(600.dp).background(Color.White).border(1.dp,Color.LightGray)
            .verticalScroll(rememberScrollState()).padding(8.dp)) {
            val root = page
            if (root == null || root.children.isEmpty()) {
                Text("표시할 내용이 없습니다. HTML 원문을 확인하세요.",color = Color.DarkGray)
            } else MediaHtmlView(root)
        }
    }
    if (showSource) SelectionContainer {
        Text(raw, Modifier.heightIn(max = 384.dp).verticalScroll(rememberScrollState()), fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun PreviewTab(title: String, active: Boolean, onClick: () -> Unit) {
    val modifier = if (active) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier
    TextButton(onClick = onClick, modifier = modifier) { Text(title, fontSize = 12.sp) }
}

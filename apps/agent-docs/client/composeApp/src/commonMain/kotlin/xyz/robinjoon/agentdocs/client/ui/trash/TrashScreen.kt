package xyz.robinjoon.agentdocs.client.ui.trash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.exportData
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.NotFoundPage
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.features.NativeFile
import xyz.robinjoon.agentdocs.client.ui.features.rememberNativeFiles
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

@Composable
fun TrashScreen(state: AppState, slug: String) {
    val space = state.space(slug)
    // Like the web, someone who cannot edit the space gets the plain not-found page, which does not say a trash is there.
    if (space?.canEdit != true) {
        NotFoundPage(state)
        return
    }
    WebPage("휴지통", maxWidth = 760.dp) {
        key(slug, state.session) { TrashContents(state, slug) }
    }
}

@Composable
private fun TrashContents(state: AppState, slug: String) {
    val trash = rememberLoad(slug) { state.store.documents(slug, trashed = true) }
    var selected by remember { mutableStateOf<ClientSummary?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val files = rememberNativeFiles()

    fun change(document: ClientSummary, destroy: Boolean) {
        if (busy || state.space(slug)?.canEdit != true || (destroy && !state.owner)) return
        busy = true
        failure = null
        selected = null
        state.launch {
            try {
                if (destroy) state.store.destroy(document.id) else state.store.untrash(document.id)
                val result = if (destroy) "영구 삭제했습니다" else "복원했습니다"
                state.message("'${document.title.ifBlank { document.path }}' 문서를 $result")
                trash.reload()
                state.refreshDocuments(slug)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                failure = error.userMessage()
            } finally {
                busy = false
            }
        }
    }

    failure?.let { ErrorBox(it, null) }
    LoadContent(trash) { list ->
        if (list.isEmpty()) MutedSmall("휴지통이 비어 있습니다.")
        else WebList {
            list.forEachIndexed { index, document ->
                WebListRow(last = index == list.lastIndex) {
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.widthIn(min = 184.dp).weight(1f)) {
                            Text(document.title.ifBlank { document.path }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            MutedSmall(trashSubtitle(document))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WebButton("복원", { change(document, false) }, small = true, enabled = !busy)
                            if (state.owner) WebButton("영구 삭제", { selected = document },
                                kind = ButtonKind.DANGER, small = true, enabled = !busy)
                        }
                    }
                }
            }
        }
        val document = selected?.takeIf { state.owner && it in list } ?: return@LoadContent
        DeleteTrashDialog(
            description = deletionDescription(document, list),
            allowExport = !state.isLocal,
            save = { files.save(NativeFile("$slug.zip", "application/zip", state.store.exportData(slug))) },
            dismiss = { selected = null },
            confirm = { change(document, true) },
        )
    }
}

internal expect fun deletionTime(iso: String): String

internal fun trashSubtitle(doc: ClientSummary): String {
    if (doc.updatedAt.isBlank()) return doc.path
    return "${doc.path} · 삭제 ${relativeTime(doc.updatedAt)} (${deletionTime(doc.updatedAt)})"
}

internal fun deletionDescription(doc: ClientSummary, entries: List<ClientSummary>): String = buildString {
    val count = entries.count { it.path.startsWith(doc.path + "/") }
    append("‘${doc.title.ifBlank { doc.path }}’ 문서와 모든 리비전·댓글을 영구 삭제합니다.")
    if (count > 0) append(" 휴지통에 있는 하위 문서 ${count}개도 함께 지웁니다.")
    append(" 되돌릴 수 없습니다.")
}

@Composable
internal fun DeleteTrashDialog(
    description: String,
    allowExport: Boolean,
    save: suspend () -> Boolean,
    dismiss: () -> Unit,
    confirm: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val web = LocalWebColors.current
    fun export() {
        if (exporting) return
        exporting = true
        message = null
        scope.launch {
            try {
                if (save()) message = "스페이스를 내보냈습니다."
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                message = error.userMessage()
            } finally {
                exporting = false
            }
        }
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        WebCard(Modifier.padding(16.dp, 32.dp).widthIn(max = 520.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()), padding = 0.dp) {
            Row(Modifier.fillMaxWidth().padding(20.dp, 16.dp, 20.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("영구 삭제", Modifier.weight(1f), color = web.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                WebIconButton(AppIcons.Close, "닫기", dismiss)
            }
            Text(description, Modifier.padding(20.dp, 16.dp, 20.dp, 0.dp), color = web.ink, fontSize = 15.sp, lineHeight = 24.sp)
            if (allowExport) {
                WebButton("삭제 전에 스페이스 내보내기", ::export, Modifier.padding(start = 8.dp, top = 8.dp), kind = ButtonKind.PLAIN, small = true, enabled = !exporting)
                message?.let { MutedSmall(it, Modifier.padding(horizontal = 20.dp)) }
            }
            Row(Modifier.align(Alignment.End).padding(20.dp, 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WebButton("취소", dismiss)
                WebButton("영구 삭제", confirm, kind = ButtonKind.DANGER, enabled = !exporting)
            }
        }
    }
}

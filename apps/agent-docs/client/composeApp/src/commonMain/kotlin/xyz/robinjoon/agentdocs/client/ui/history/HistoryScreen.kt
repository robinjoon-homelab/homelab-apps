package xyz.robinjoon.agentdocs.client.ui.history

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.*

@Composable
fun HistoryScreen(state: AppState, documentId: String) {
    key(state.session, documentId) {
        val current = rememberLoad(documentId) { state.store.open(documentId) }
        val failure = (current.state as? Load.Failed)?.error
        if (failure?.message in listOf("접근 권한이 없습니다.", "대상을 찾을 수 없거나 서버에서 이 기능을 지원하지 않습니다.")) {
            WebEmptyState("접근할 수 없는 문서", "이 문서를 볼 권한이 없거나 문서가 삭제되었습니다.") {
                WebButton("홈으로", { state.navigateTop(Route.Home) })
            }
        } else {
            LoadContent(current) { document ->
                key(document.version) {
                    HistoryPage(state, document, current::reload)
                }
            }
        }
    }
}

@Composable
private fun HistoryPage(state: AppState, document: ClientDocument, refresh: () -> Unit) {
    val id = document.id
    val route = state.route as? Route.History
    val reply = route?.replyRevision?.takeIf { it > 0 }
    val editable = document.permission in setOf("edit", "owner")
    var period by remember { mutableStateOf(HistoryPeriod()) }
    var pair by remember { mutableStateOf<List<Long>?>(null) }
    val revisions = rememberLoad(period) {
        val items = state.store.revisions(id, period.actor, period.from, period.to)
        // 편집기 이탈로 뒤늦게 확정된 리비전까지 반영한다.
        items.sortedByDescending { it.revision } to state.store.open(id).revision
    }
    val threads = rememberLoad(id) { state.store.threads(id) }
    val items = revisions.value?.first.orEmpty()
    var current by remember(revisions.value) { mutableLongStateOf(revisions.value?.second ?: document.revision) }
    val selected = reply ?: defaultRevision(items, current, route?.revision)
    val range = comparisonRange(pair, reply, selected)
    val comparison = rememberLoad(range, if (range?.to == null) current else null) {
        range?.let { state.store.compareHistory(id, it) }
    }
    val result = comparison.value
    LaunchedEffect(result) {
        if (range?.to == null && result != null) current = maxOf(current, result.diff.to)
    }
    val single = pair == null && reply == null
    val revision = items.firstOrNull { it.revision == (if (pair == null && reply != null) reply else range?.from) }
    val space = document.summary.space
    val web = LocalWebColors.current
    fun returnToDocument() = state.replace(state.flowRoute(space, id))

    WebPage(null, maxWidth = 1200.dp, scroll = false) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val narrow = maxWidth <= 836.dp
            val sidebar: @Composable () -> Unit = {
                HistorySidebar(
                    revisions, period, { period = it }, current, pair, selected, threads.value.orEmpty(),
                    toggle = { pair = if (pair == null) listOfNotNull(selected) else null },
                    select = { n ->
                        val picks = pair
                        if (picks != null) pair = togglePair(picks, n)
                        else state.replace(Route.History(id, n))
                    },
                    thread = { state.navigate(state.flowRoute(space, id, it)) },
                )
            }
            val header: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(Modifier.heightIn(min = 21.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(state.space(space)?.name ?: space, Modifier.clickable { state.navigate(Route.Space(space)) },
                                color = web.action, fontSize = 13.sp, lineHeight = 21.sp)
                            MutedSmall(" · ${document.summary.path}")
                        }
                        Text("${document.title.ifEmpty { "제목 없음" }} · 기록", Modifier.heightIn(min = 39.dp).padding(top = 2.dp), fontSize = 30.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold)
                    }
                    WebButton("문서로 돌아가기", ::returnToDocument)
                }
                MutedSmall(when {
                    !editable -> "읽기 전용입니다. 휴지통 밖에서 편집 권한이 있을 때만 복원할 수 있습니다."
                    !single -> "비교 전용입니다. 현재 버전과 비교할 때만 복원할 수 있습니다."
                    else -> "복원하면 현재 경로를 유지합니다. 내용이 달라질 때만 새 리비전이 생깁니다. 수정·삭제된 블록은 블록 보기에서 복원할 수 있습니다."
                }, Modifier.padding(top = 26.dp, bottom = 16.dp))
            }
            Column(Modifier.fillMaxSize()) {
                if (!narrow) header()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    if (!narrow) Column(Modifier.width(300.dp).verticalScroll(rememberScrollState())) { sidebar() }
                    HistoryDetail(state, document, comparison, threads, range, current, single && editable,
                        pair != null, refresh, ::returnToDocument, Modifier.weight(1f)) {
                        if (narrow) {
                            header()
                            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) { sidebar() }
                            Spacer(Modifier.height(24.dp))
                        }
                        if (revision != null) key(revision.revision, revision.name) {
                            RevisionMetadata(state, id, revision, editable, revisions::reload)
                        }
                    }
                }
            }
        }
    }
}

/** Keeps the list item it is in while it is out of sight, with the input and the requests under way in it. */
@Composable
private fun KeepItem() {
    val item = LocalPinnableContainer.current
    DisposableEffect(item) {
        val pinned = item?.pin()
        onDispose { pinned?.release() }
    }
}

/** The comparison and its controls, scrolling together with what stands above them in [lead]. */
@Composable
internal fun HistoryDetail(
    state: AppState, document: ClientDocument, comparison: LoadHandle<HistoryComparison?>,
    threads: LoadHandle<List<ClientThread>>, range: HistoryRange?, current: Long, canRestore: Boolean,
    pair: Boolean, refresh: () -> Unit, done: () -> Unit,
    modifier: Modifier = Modifier, lead: @Composable () -> Unit = {},
) {
    val web = LocalWebColors.current
    val scope = rememberCoroutineScope()
    var markdown by remember { mutableStateOf(false) }
    var changed by remember { mutableStateOf(false) }
    var confirm by remember(range) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember(range) { mutableStateOf<Exception?>(null) }
    val result = comparison.value
    val diff = result?.diff
    val initial = !pair && range?.to == 1L
    val restore = canRestore && range != null && range.from != maxOf(current, diff?.to ?: 0L)
    val onlyChanged = changed && !initial
    val rows = remember(result, onlyChanged) { result?.rows.orEmpty().filter { !onlyChanged || it.change != null } }
    val opened = remember(result) { OpenedBlocks() }

    fun applyRestore(blockId: String?) {
        if (busy || !restore || result == null) return
        busy = true
        failure = null
        scope.launch {
            try {
                if (blockId == null) state.store.restore(document, range.from)
                else state.store.restoreBlock(document, range.from, blockId)
                done()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                failure = error
            } finally {
                busy = false
            }
        }
    }

    val problem: @Composable () -> Unit = {
        failure?.let { error ->
            Text(error.userMessage(), color = web.danger)
            if (error is ClientConflict) WebButton("현재 내용과 다시 비교", {
                confirm = false
                failure = null
                refresh()
                comparison.reload()
                threads.reload()
            })
        }
    }
    LazyColumn(modifier) {
        item {
            KeepItem()
            Column {
                lead()
                if (!confirm) {
                    problem()
                    if (busy) MutedSmall("블록을 복원하고 있습니다.")
                }
                FlowRow(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(when {
                        range == null -> if (pair) "비교할 리비전 두 개를 고르세요" else "리비전을 고르세요"
                        initial -> "rev 1 · 첫 리비전"
                        range.to == null -> "rev ${range.from} → 현재 (rev ${diff?.to ?: current})"
                        else -> "rev ${range.from} → rev ${range.to}"
                    }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    if (diff != null) HistoryCounts(diff)
                    FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        HistoryCheck("변경만", onlyChanged, !initial) { changed = !changed }
                        WebSegmented(listOf(false to "블록", true to "마크다운"), markdown, { markdown = it })
                        if (restore) WebButton("이 버전으로 복원", { confirm = true; failure = null }, small = true,
                            enabled = result != null && threads.value != null && !busy, icon = AppIcons.History)
                    }
                }
                HorizontalDivider(color = web.line)
                Spacer(Modifier.height(16.dp))
                if (restore && threads.state is Load.Failed) LoadContent(threads) {}
                LoadContent(comparison) { value ->
                    if (value != null) key(value) {
                        if (markdown) HistoryMarkdown(value.diff.unified)
                        else if (rows.isEmpty()) Text(if (initial) "첫 리비전에 본문이 없습니다." else "두 버전의 본문이 같습니다.", color = web.muted)
                    }
                }
            }
        }
        if (!markdown) historyBlocks(rows, opened, range?.to == null, if (restore && !busy) ::applyRestore else null)
    }
    if (confirm && restore && result != null) {
        AlertDialog(
            onDismissRequest = { if (!busy) { confirm = false; failure = null } },
            title = { Text("rev ${range.from}(으)로 복원") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("블록 ${result.diff.changes.size}개가 되돌아가고 스레드 ${result.detached(threads.value.orEmpty())}개가 분리됩니다.")
                    MutedSmall("선택한 리비전의 본문, 제목, 상태, 태그, 담당자를 현재 스페이스와 경로에 새 리비전으로 저장합니다. 분리 수는 추정치이며 복원 후 서버가 앵커를 다시 맞춥니다.")
                    problem()
                }
            },
            dismissButton = { WebButton("취소", { confirm = false; failure = null }, enabled = !busy) },
            confirmButton = { WebButton("복원", { applyRestore(null) }, kind = ButtonKind.PRIMARY, enabled = !busy) },
        )
    }
}

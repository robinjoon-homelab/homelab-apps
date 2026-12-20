package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.common.*

@Composable
fun DocumentLifecycle(state: AppState, document: ClientDocument, onChanged: () -> Unit) {
    if (state.isLocal) return
    val prior = state.backStack.getOrNull(state.backStack.lastIndex - 1) as? Route.Feature
    val space = document.summary.space
    val loaded = rememberLoad(document.id, document.version) { state.store.libraryLink(space, document.id) }
    var dialog by remember(document.id) { mutableStateOf("") }
    val close = { dialog = "" }
    val editable = document.permission in setOf("edit", "owner")
    val current = loaded.value
    val definition = current?.definition
    val active = definition?.states?.find { it.id == current.stateId }
    LibraryActions {
        if (prior?.key == "board" && prior.space == space) LibraryButton("보드로 돌아가기", small = true) { state.back() }
        if (loaded.state is Load.Failed) LibraryButton("라이프사이클 다시 조회", small = true) { loaded.reload() }
        if (active != null) LibraryButton("${definition.name} · ${active.name}", small = true) { dialog = "move" }
        if (editable && loaded.state is Load.Ready) {
            WebButton(if (current == null) "라이프사이클 연결" else "라이프사이클 변경",
                { dialog = "attach" }, kind = ButtonKind.GHOST, small = true)
        }
    }
    if (dialog == "attach" && editable) {
        AttachDialog(state, document, current, close) {
            loaded.reload()
            onChanged()
        }
    }
    if (dialog == "move" && definition != null) {
        LibraryMove(state.store, current.card(document, editable), definition, close) {
            val fresh = state.store.libraryLink(space, document.id)
            loaded.state = Load.Ready(fresh)
            fresh?.definition?.let { fresh.card(document, editable) to it }
        }
    }
}

private fun LibraryLink.card(document: ClientDocument, editable: Boolean) =
    LibraryCard(document.id, document.title, stateId, version, editable)

@Composable
private fun AttachDialog(
    app: AppState,
    document: ClientDocument,
    initial: LibraryLink?,
    close: () -> Unit,
    refresh: () -> Unit,
) {
    val space = document.summary.space
    val action = libraryAction()
    val choices = rememberLoad(space) { app.store.libraryDefinitions(space, true) }
    val latest by rememberUpdatedState(document)
    var selected by remember { mutableStateOf<LibraryDefinition?>(null) }
    var destination by remember { mutableStateOf("") }
    var stale by remember { mutableStateOf(false) }
    var expected by remember { mutableStateOf(initial) }
    val dismiss = { if (!action.pending) close() }
    val definition = selected
    val currentId = expected?.takeIf { it.definitionId == definition?.id }?.stateId
    LibraryDialog(if (expected == null) "라이프사이클 연결" else "라이프사이클 변경", dismiss, footer = {
        LibraryActions {
            LibraryButton("문서로 돌아가기", enabled = !action.pending, click = dismiss)
            if (definition != null && !stale) {
                LibraryButton("이 문서에 연결", true, enabled = !action.pending && definition.states.any { it.id == destination }) {
                    if (currentId == destination) close() else action.run {
                        check(app.inputGuard?.save() != false) { "문서를 먼저 저장하세요." }
                        try {
                            app.store.attachLibrary(latest, expected, LibraryTarget(definition, destination), action.operation)
                            app.message("라이프사이클을 연결했습니다")
                            close()
                            refresh()
                        } catch (_: ClientConflict) {
                            stale = true
                            action.error = "연결 조건이 바뀌었습니다. 현재 연결과 정의를 다시 확인하세요."
                        } catch (failure: IllegalStateException) {
                            stale = true
                            throw failure
                        }
                    }
                }
            }
        }
    }) {
        Text(document.title.ifBlank { "제목 없는 문서" })
        LibraryError(action)
        if (stale) {
            LibraryButton("현재 연결과 정의 다시 조회", enabled = !action.pending) {
                action.run {
                    expected = app.store.libraryLink(space, document.id)
                    selected = null
                    destination = ""
                    choices.reload()
                    refresh()
                    stale = false
                }
            }
        } else if (definition == null) {
            LoadContent(choices) { list ->
                if (list.isEmpty()) LibraryHint("연결할 수 있는 정의가 없습니다.")
                list.forEach { item ->
                    LibraryPanel(Modifier.clickable {
                        selected = item
                        destination = expected?.takeIf { it.definitionId == item.id }?.stateId ?: item.startStateId
                    }) {
                        Text(item.name, fontWeight = FontWeight.Bold)
                        LibraryHint("${libraryLabel(item.builtIn, item.scope)} · 시작 상태 · ${item.start?.name}")
                    }
                }
            }
        } else {
            LibraryButton("‹ 정의 다시 선택", enabled = !action.pending) { selected = null }
            LibraryHint("시작 상태 · ${definition.start?.name.orEmpty()}")
            LibraryStates(definition, currentId, destination, !action.pending) { destination = it }
        }
    }
}

@Composable
private fun LibraryStates(
    definition: LibraryDefinition,
    current: String?,
    selected: String,
    enabled: Boolean,
    choose: (String) -> Unit,
) {
    Text(definition.name, fontWeight = FontWeight.Bold)
    definition.states.forEach { item ->
        val start = if (item.id == definition.startStateId) " · 시작" else ""
        val active = if (item.id == current) " · 현재" else ""
        LibraryChoice(item.copy(name = item.name + start + active), selected, enabled, choose)
    }
}

@Composable
internal fun LibraryChoice(item: LibraryState, selected: String, enabled: Boolean, choose: (String) -> Unit) {
    val checked = item.id == selected
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
    val colors = MaterialTheme.colorScheme
    val border = if (checked) colors.primary else colors.outlineVariant
    val background = if (checked) colors.primary.copy(alpha = .07f) else colors.surface
    Row(Modifier.fillMaxWidth().background(background, shape).border(1.dp, border, shape)
        .selectable(checked, enabled, role = androidx.compose.ui.semantics.Role.RadioButton) { choose(item.id) }
        .padding(horizontal = 13.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RadioButton(checked, null, enabled = enabled)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.name, fontWeight = FontWeight.Bold)
            LibraryHint(item.meaning)
        }
    }
}

@Composable
internal fun LibraryMove(
    store: ClientStore,
    initial: LibraryCard,
    definition: LibraryDefinition,
    close: () -> Unit,
    refresh: suspend () -> Pair<LibraryCard, LibraryDefinition>?,
) {
    val action = libraryAction()
    var latest by remember { mutableStateOf<Pair<LibraryCard, LibraryDefinition>?>(initial to definition) }
    var destination by remember { mutableStateOf(initial.stateId) }
    var stale by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val dismiss = { if (!action.pending) close() }
    suspend fun reload() {
        stale = true
        latest = refresh()
        destination = latest?.first?.stateId.orEmpty()
        stale = false
    }
    val pair = latest
    val enabled = !action.pending && !stale && initial.editable == true && pair?.first?.editable == true
    LibraryDialog(if (initial.editable == true) "문서 상태 이동" else "문서의 현재 상태", dismiss, footer = {
        LibraryActions {
            LibraryButton("취소", enabled = !action.pending, click = dismiss)
            if (initial.editable == true && pair != null) {
                val (card, source) = pair
                val same = card.stateId == destination
                LibraryButton(if (same) "현재 상태 유지" else "상태 이동", true,
                    enabled = enabled) {
                    if (same) close() else action.run {
                        try {
                            store.moveLibrary(card, LibraryTarget(source, destination), action.operation)
                            notice = "상태를 이동했습니다. 최신 상태를 확인합니다."
                            reload()
                            close()
                        } catch (_: ClientConflict) {
                            notice = "다른 곳에서 상태가 바뀌었습니다. 최신 상태를 확인하고 목적지를 다시 선택하세요."
                            reload()
                        } catch (failure: IllegalStateException) {
                            stale = true
                            latest = null
                            throw failure
                        }
                    }
                }
            }
        }
    }) {
        Text(initial.title.ifBlank { "제목 없는 문서" })
        LibraryError(action)
        if (notice.isNotEmpty()) LibraryHint(notice)
        if (stale) LibraryButton("최신 상태 다시 조회", enabled = !action.pending) { action.run { reload() } }
        if (pair == null) LibraryHint("이 보드에서 문서의 현재 상태를 볼 수 없습니다.") else {
            val (card, source) = pair
            LibraryStates(source, card.stateId, destination, enabled) { destination = it }
        }
    }
}

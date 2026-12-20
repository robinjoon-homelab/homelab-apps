package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlin.uuid.Uuid

internal class DefinitionDraft(initial: LibraryDefinition, activeId: String = "") {
    var base by mutableStateOf(initial)
    var draft by mutableStateOf(initial)
    var selected by mutableStateOf(activeId)
    var removing by mutableStateOf<LibraryState?>(null)
    var conflict by mutableStateOf(false)
    var latest by mutableStateOf<LibraryDefinition?>(null)
    val active get() = draft.states.find { it.id == selected } ?: draft.states.firstOrNull()
    fun persisted(id: String) = base.id.isNotEmpty() && base.states.any { it.id == id }

    fun removable(id: String) = !conflict && draft.states.size > 1 && !(persisted(id) && base.states.size == 1)

    val valid get() = !conflict && (base.id.isEmpty() || draft != base) && draft.start != null && draft.name.isNotBlank() &&
        draft.states.all { it.name.isNotBlank() && it.meaning.isNotBlank() }

    fun add() {
        val state = LibraryState(Uuid.random().toString(), "", "")
        draft = draft.copy(states = draft.states + state, startStateId = draft.startStateId.ifEmpty { state.id })
        selected = state.id
    }

    fun move(index: Int, delta: Int) {
        val states = draft.states.toMutableList()
        states.add(index + delta, states.removeAt(index))
        draft = draft.copy(states = states)
    }

    fun update(state: LibraryState) {
        draft = draft.copy(states = draft.states.map { if (it.id == state.id) state else it })
    }

    fun removed(id: String, destination: String?, saved: LibraryDefinition?) {
        draft = draft.without(id, destination)
        selected = destination.orEmpty()
        removing = null
        if (saved == null) return
        val expected = base.without(id, destination).copy(version = saved.version)
        if (saved == expected) {
            base = saved
            draft = draft.copy(version = saved.version)
        } else {
            latest = saved
            conflict = true
        }
    }
}

@Composable
internal fun LibraryDefinitionEditor(context: LibraryContext, initial: LibraryDefinition, selected: String = "") {
    val form = remember(initial, selected) { DefinitionDraft(initial, selected) }
    val action = libraryAction()
    val editing = initial.id.isNotEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        LibraryHeading(if (editing) "라이프사이클 정의 편집" else "새 라이프사이클 정의")
        LibraryActions {
            if (editing) LibraryButton("문서 보드") { context.board(initial.id) }
            LibraryButton("정의 목록") { context.open() }
        }
        LibraryHint("상태를 선택해 의미와 연결 문서를 확인합니다.")
        LibraryError(action)
        if (form.conflict) DefinitionConflict(context, form, action)
        OutlinedTextField(form.draft.name, { form.draft = form.draft.copy(name = it) }, Modifier.fillMaxWidth(),
            enabled = !action.pending, label = { Text("정의 이름") }, singleLine = true)
        LibraryScope(form.draft.scope, !editing && context.app.owner, action.pending) {
            form.draft = form.draft.copy(scope = it)
        }
        StateEditor(context, form, !action.pending)
        LibraryButton(if (action.pending) "처리 중…" else "정의 저장", true, enabled = form.valid && !action.pending) {
            action.run { saveDefinition(context, form, action) }
        }
    }
    form.removing?.let { RemoveState(context, form, it) }
}

private suspend fun saveDefinition(context: LibraryContext, form: DefinitionDraft, action: LibraryAction) {
    try {
        val saved = context.store.saveLibraryDefinition(context.slug, form.draft, action.operation)
        val selected = saved.states.getOrNull(form.draft.states.indexOf(form.active))
        context.app.message("정의를 저장했습니다")
        context.app.replace(Route.Feature("lifecycles", context.slug, "detail:${saved.id}:${selected?.id.orEmpty()}"))
    } catch (failure: ClientConflict) {
        if (form.base.id.isEmpty()) throw failure
        form.conflict = true
    }
}

@Composable
private fun DefinitionConflict(context: LibraryContext, form: DefinitionDraft, action: LibraryAction) {
    Text("다른 곳에서 정의가 바뀌었습니다. 편집 중인 내용은 아래에 남아 있습니다.")
    val fresh = form.latest
    if (fresh == null) {
        LibraryButton("최신 판본 보기", enabled = !action.pending) {
            action.run { form.latest = context.store.libraryDefinition(context.slug, form.base.id) }
        }
    } else {
        LibraryPanel {
            Text("최신 판본 · ${fresh.name}")
            fresh.states.forEach { LibraryHint("${it.name} · ${it.meaning}") }
            LibraryButton("현재 입력을 버리고 최신 판본 열기") {
                form.base = fresh
                form.draft = fresh
                form.selected = fresh.startStateId
                form.conflict = false
                form.latest = null
                action.error = null
            }
        }
    }
}

@Composable
private fun StateEditor(context: LibraryContext, form: DefinitionDraft, enabled: Boolean) {
    val selected = form.active
    LibraryPanel {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("상태 순서", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            LibraryActions {
                LibraryButton(if (selected == null) "첫 상태 추가" else "상태 추가", enabled = enabled) { form.add() }
                if (selected != null) LibraryButton("상태 제거", enabled = enabled && form.removable(selected.id)) {
                    form.removing = selected
                }
            }
        }
        if (selected == null) LibraryHint("상태를 하나 이상 추가하세요.") else BoxWithConstraints {
            if (maxWidth < 640.dp) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StateList(form)
                StateFields(context, form, selected, enabled)
            } else Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(Modifier.weight(1f)) { StateList(form) }
                Box(Modifier.weight(2f)) { StateFields(context, form, selected, enabled) }
            }
        }
    }
}

@Composable
private fun StateList(form: DefinitionDraft) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        form.draft.states.forEach { item ->
            LibraryPanel(Modifier.clickable { form.selected = item.id }, form.active == item) {
                Text(item.name.ifBlank { "이름 없는 상태" }, fontWeight = FontWeight.Bold)
                if (form.draft.startStateId == item.id) LibraryHint("시작 상태", true)
            }
        }
    }
}

@Composable
private fun StateFields(context: LibraryContext, form: DefinitionDraft, item: LibraryState, enabled: Boolean) {
    val index = form.draft.states.indexOf(item)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(item.name, { form.update(item.copy(name = it)) }, Modifier.fillMaxWidth(),
            enabled = enabled, label = { Text("상태 이름") }, singleLine = true)
        OutlinedTextField(item.meaning, { form.update(item.copy(meaning = it)) }, Modifier.fillMaxWidth(),
            enabled = enabled, label = { Text("상태의 의미") }, minLines = 3)
        if (form.persisted(item.id)) {
            val board = rememberLoad(form.base) { context.store.libraryBoard(context.slug, form.base.id) }
            LoadContent(board) { LibraryHint("볼 수 있는 연결 문서 ${it.cards.count { card -> card.stateId == item.id }}개") }
        }
        LibraryActions {
            LibraryButton("시작 상태로 지정", small = true, enabled = enabled && item.id != form.draft.startStateId) {
                form.draft = form.draft.copy(startStateId = item.id)
            }
            LibraryButton("한 칸 위로", small = true, enabled = enabled && index > 0) { form.move(index, -1) }
            LibraryButton("한 칸 아래로", small = true, enabled = enabled && index < form.draft.states.lastIndex) { form.move(index, 1) }
        }
    }
}

@Composable
private fun RemoveState(context: LibraryContext, form: DefinitionDraft, state: LibraryState) {
    val base = form.base.takeIf { form.persisted(state.id) }
    val request = base?.let { LibraryRemoval(context.slug, it, state.id) }
    val action = libraryAction()
    var generation by remember { mutableIntStateOf(0) }
    var stale by remember { mutableStateOf(false) }
    val impact = rememberLoad(request, generation) { request?.let { context.store.libraryImpact(it) } }
    val close = { if (!action.pending) form.removing = null }
    var destination by remember(generation) { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    val decision = if (!stale && impact.state is Load.Ready) RemovalDecision(form, state.id, impact.value, destination) else null

    suspend fun reviewLatest() {
        val latest = context.store.libraryDefinition(context.slug, form.base.id)
        if (latest.version != form.base.version) {
            form.conflict = true
            form.latest = latest
            form.removing = null
        } else {
            stale = false
            generation++
        }
    }

    fun confirm() = action.run {
        if (decision == null || !decision.ready) return@run
        try {
            val target = decision.chosen?.id
            val saved = if (request != null && decision.preview != null) {
                context.store.removeLibraryState(request, decision.preview, target, action.operation)
            } else null
            form.removed(state.id, target, saved)
        } catch (_: ClientConflict) {
            stale = true
            notice = "제거 조건이 바뀌었습니다. 최신 영향을 확인하고 다시 선택하세요."
            reviewLatest()
        } catch (failure: IllegalStateException) {
            stale = true
            throw failure
        }
    }

    LibraryDialog("‘${state.name.ifBlank { "이름 없는 상태" }}’ 상태 제거", close, footer = {
        LibraryActions {
            LibraryButton("취소", enabled = !action.pending, click = close)
            WebButton(decision?.label ?: "상태 제거", ::confirm, kind = ButtonKind.DANGER,
                enabled = decision?.ready == true && !action.pending)
        }
    }) {
        LibraryError(action)
        if (notice.isNotEmpty()) LibraryHint(notice)
        when {
            stale || impact.state is Load.Failed -> {
                (impact.state as? Load.Failed)?.let { LibraryHint(it.error.userMessage()) }
                LibraryButton("제거 영향 다시 조회", enabled = !action.pending) { action.run { reviewLatest() } }
            }
            decision == null -> LibraryHint("제거 영향을 확인하는 중…")
            else -> RemovalChoices(decision, destination, !action.pending) { destination = it }
        }
    }
}

private class RemovalDecision(
    form: DefinitionDraft,
    id: String,
    val preview: LibraryImpact?,
    destination: String,
) {
    private val source = if (preview == null) form.draft else preview.definition ?: form.base
    val remaining = preview?.destinations ?: source.states.filterNot { it.id == id }
    val count = preview?.affectedCount ?: 0
    val start = id == source.startStateId || id == form.draft.startStateId
    val chosen = remaining.find { it.id == destination }
    val ready = remaining.isNotEmpty() && (chosen != null || (!start && count == 0)) &&
        (preview == null || preview.impactToken.isNotBlank())
    val label = when {
        count > 0 -> chosen?.let { "${count}개 문서를 ${it.name}(으)로 옮기고 상태 제거" } ?: "목적지를 선택하세요"
        start -> chosen?.let { "${it.name}에서 시작하도록 상태 제거" } ?: "새 시작 상태를 선택하세요"
        else -> "문서 이동 없이 상태 제거"
    }
}

@Composable
private fun RemovalChoices(decision: RemovalDecision, destination: String, enabled: Boolean, choose: (String) -> Unit) {
    val count = decision.count
    val heading = when {
        decision.preview == null -> "편집 중인 작업본에서 상태를 제거합니다."
        count > 0 -> "이 상태의 문서 ${count}개를 모두 옮깁니다."
        else -> "이 상태에 연결된 문서가 없습니다."
    }
    Text(heading, fontWeight = FontWeight.Bold)
    LibraryHint(when {
        decision.preview == null -> "정의를 저장할 때 반영됩니다."
        count > 0 -> "같은 정의에 남아 있는 상태 하나를 고르세요. 모든 문서가 그 상태로 함께 이동합니다."
        else -> "연결 문서의 이동 없이 상태를 제거합니다."
    })
    if (decision.start) LibraryHint("지정한 목적지가 새 시작 상태가 됩니다.")
    if (count > 0 || decision.start) {
        val label = if (count > 0) "전체 문서의 목적지" else "새 시작 상태"
        Text(label, fontWeight = FontWeight.Bold)
        decision.remaining.forEach { LibraryChoice(it, destination, enabled, choose) }
    }
}

package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import xyz.robinjoon.agentdocs.client.editor.flow.flowFrames
import xyz.robinjoon.agentdocs.client.editor.flow.flowThemes
import kotlinx.coroutines.CancellationException

private class CreationForm(val request: NewDocumentRequest, initial: String?) {
    var title by mutableStateOf("")
    var path by mutableStateOf(request.parent.orEmpty())
    var flow by mutableStateOf(false)
    var frame by mutableStateOf("phone")
    var prefix by mutableStateOf("M")
    var selection by mutableStateOf(initial)
    var lifecycle by mutableStateOf<LibraryDefinition?>(null)
    var blocked by mutableStateOf(false)
    var dialog by mutableStateOf("")
    var reviewed by mutableStateOf<LibraryTemplate?>(null)

    fun select(id: String) {
        selection = id
        blocked = false
        dialog = ""
    }

    suspend fun checkVersion(store: ClientStore, item: LibraryTemplate) {
        blocked = try {
            store.libraryTemplate(request.space, item.id).version != item.version
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            true
        }
    }
}

@Composable
fun LibraryNewDocument(state: AppState, request: NewDocumentRequest) {
    LibraryCreationDialog(state, request, null) { state.newDocument = null }
}

@Composable
internal fun LibraryCreationDialog(state: AppState, request: NewDocumentRequest, initial: String?, close: () -> Unit) {
    val form = remember(request, initial) { CreationForm(request, initial) }
    val action = libraryAction()
    val space = request.space
    val context = LibraryContext(state, state.space(space) ?: ClientSpace(space, space, "read"))
    val list = rememberLoad(space) { state.store.libraryTemplates(space) }
    val items = list.value.orEmpty().map { if (it.id == form.reviewed?.id) form.reviewed ?: it else it }
    val selected = form.selection ?: list.value?.firstOrNull { it.builtIn }?.id ?: list.value?.let { "" }
    val item = items.find { it.id == selected }
    val body = rememberLoad(space, item) { item?.let { state.store.libraryTemplate(space, it.id, it.version) } }
    val flow = remember(form.frame, form.prefix) { LibraryFlow(form.frame, form.prefix) }
    val ready = form.flow || (!form.blocked && (selected == "" || body.value != null))
    LaunchedEffect(form.selection, form.flow, form.lifecycle, form.reviewed) { action.error = null }
    val dismiss = { if (!action.pending) close() }
    LibraryDialog("새 문서", dismiss, 520, footer = {
        LibraryActions {
            LibraryButton("취소", enabled = !action.pending, click = dismiss)
            LibraryButton(if (action.pending) "만드는 중…" else "문서 만들기", true, enabled = ready && !action.pending) {
                val path = form.path.takeUnless { !form.flow && it == request.parent }.orEmpty()
                val draft = LibraryCreation(form.title, path, request.parent, item, form.lifecycle, flow.takeIf { form.flow })
                action.run {
                    val id = try {
                        state.store.createLibraryDocument(space, draft, action.operation)
                    } catch (failure: ClientConflict) {
                        if (draft.flow == null && item != null) form.checkVersion(state.store, item)
                        throw failure
                    }
                    state.refreshDocuments(space)
                    close()
                    state.navigate(if (draft.flow == null) Route.Document(id, created = true) else Route.Feature("design", space, id))
                }
            }
        }
    }) {
        CreationFields(state, form, action.pending)
        if (!form.flow) {
            CreationTemplates(list, form, selected, action.pending) {
                close()
                state.navigate(Route.Feature("templates", space))
            }
            if (list.value != null && !selected.isNullOrEmpty() && item == null) {
                Text("선택한 템플릿을 사용할 수 없습니다. 다른 템플릿을 선택하세요.")
            }
            CreationPreview(context, form, body)
            CreationLifecycle(form, action.pending)
        }
        LibraryError(action)
    }
    when (form.dialog) {
        "preview" -> body.value?.let { LibraryPreview(context, it, "새 문서로 돌아가기", { form.dialog = "" }) {
            LibraryHint("라이프사이클 · " + (form.lifecycle?.name ?: "연결 안 함"))
        } }
        "review" -> item?.let { ReviewTemplate(context, form, it.id) }
        "lifecycle" -> ChooseDefinition(state, form)
    }
}

@Composable
private fun CreationFields(state: AppState, form: CreationForm, busy: Boolean) {
    val space = form.request.space
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        val parent = form.request.parent?.trimEnd('/')?.let { " / $it" }.orEmpty()
        LibraryHint("새 문서가 만들어질 스페이스 · " + (state.space(space)?.name ?: space) + parent, true)
        CreationSelect("문서 유형", if (form.flow) "flow" else "doc",
            mapOf("doc" to "일반 문서", "flow" to "화면 흐름 문서"), !busy) { form.flow = it == "flow" }
    }
    CreationInput("제목", form.title, !busy) { form.title = it }
    val path = form.path.takeUnless { !form.flow && it == form.request.parent }.orEmpty()
    CreationInput("경로", path, !busy, "guides/setup") { form.path = it }
    LibraryHint("슬래시 앞부분은 상위 문서입니다. 예: guides/setup은 guides 문서 아래에 놓이고, 없는 상위 문서는 빈 문서로 함께 만듭니다.", true)
    if (form.flow) {
        Text("문서 기본 틀")
        val frames = flowFrames.mapValues { (_, frame) -> "${frame.label} ${frame.width}×${frame.height}" }
        CreationSelect("문서 기본 틀", form.frame, frames, !busy) { form.frame = it }
        CreationInput("화면 ID 접두어", form.prefix, !busy) {
            form.prefix = it.uppercase().filter { c -> c in 'A'..'Z' || c in '0'..'9' }.take(4)
        }
        LibraryHint("기본 테마 Homelab ${flowThemes["homelab"]}으로 편집을 시작합니다. 빈 화면 ${form.prefix.ifEmpty { "S" }}-01 하나가 들어 있습니다.")
    }
}

@Composable
private fun CreationInput(label: String, value: String, enabled: Boolean, hint: String = "", change: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        BasicTextField(value, change,
            modifier = Modifier.fillMaxWidth().heightIn(min = 34.dp).semantics { contentDescription = label }
                .border(1.dp, colors.outline, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            enabled = enabled, singleLine = true, cursorBrush = SolidColor(colors.primary),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
            decorationBox = { inner ->
                Box {
                    if (hint.isNotEmpty() && value.isEmpty()) LibraryHint(hint, true)
                    inner()
                }
            })
    }
}

@Composable
private fun CreationSelect(label: String, selected: String, options: Map<String, String>, enabled: Boolean, change: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.semantics { contentDescription = label }) {
        LibraryButton(options.getValue(selected) + "  ▾", small = true, enabled = enabled) { expanded = true }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { expanded = false; change(id) })
            }
        }
    }
}

@Composable
private fun CreationTemplates(list: LoadHandle<List<LibraryTemplate>>, form: CreationForm, selected: String?, busy: Boolean, manage: () -> Unit) {
    LibraryActions {
        Text("템플릿", fontWeight = FontWeight.Bold)
        LibraryButton("템플릿 편집", small = true, enabled = !busy, click = manage)
    }
    if (list.value == null) LoadContent(list) {}
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (builtIn in listOf(true, false)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LibraryHint(if (builtIn) "기본 제공 · 모든 스페이스" else "사용자 정의", true)
                list.value.orEmpty().filter { it.builtIn == builtIn }.forEach { item ->
                    val scope = if (item.scope == "global") "모든 스페이스" else "현재 스페이스"
                    TemplateOption(item.name, if (builtIn) null else scope, selected == item.id, !busy) { form.select(item.id) }
                }
                if (builtIn) TemplateOption("빈 문서", "본문 없이 시작", selected == "", !busy) { form.select("") }
            }
        }
    }
}

@Composable
private fun CreationPreview(context: LibraryContext, form: CreationForm, body: LoadHandle<LibraryTemplate?>) {
    LibraryPanel {
        LibraryHint("본문 미리보기")
        LoadContent(body) { item ->
            if (item == null) LibraryHint("본문 없이 시작합니다.") else {
                Text(item.name, fontWeight = FontWeight.Bold)
                LibraryButton("전체 본문 보기", small = true) { form.dialog = "preview" }
                LibraryBody(context, item, 246)
            }
        }
        if (form.blocked || body.state is Load.Failed) {
            LibraryButton("최신 본문 확인") { form.dialog = "review" }
        }
    }
}

@Composable
private fun ReviewTemplate(context: LibraryContext, form: CreationForm, id: String) {
    val latest = rememberLoad(id) { context.store.libraryTemplate(form.request.space, id) }
    LibraryDialog("최신 본문 확인", { form.dialog = "" }, 820) {
        LoadContent(latest) {
            Text(it.name)
            LibraryBody(context, it, 440)
            LibraryButton("이 본문 사용", true) {
                form.reviewed = it
                form.select(id)
            }
        }
        LibraryButton("새 문서로 돌아가기") { form.dialog = "" }
    }
}

@Composable
private fun CreationLifecycle(form: CreationForm, busy: Boolean) {
    val current = form.lifecycle
    Text("라이프사이클 · 선택 사항", fontWeight = FontWeight.Bold)
    Text(current?.let { "${it.name} · ${it.start?.name}에서 시작" } ?: "연결 안 함")
    LibraryActions {
        if (current != null) LibraryButton("선택 해제", small = true, enabled = !busy) { form.lifecycle = null }
        LibraryButton(if (current == null) "라이프사이클 선택" else "선택 변경", small = true, enabled = !busy) { form.dialog = "lifecycle" }
    }
    LibraryHint(current?.start?.meaning ?: "지금 선택하거나 문서를 만든 뒤에 연결할 수 있습니다.", true)
}

@Composable
private fun ChooseDefinition(state: AppState, form: CreationForm) {
    val list = rememberLoad(form.request.space) { state.store.libraryDefinitions(form.request.space, true) }
    var detail by remember { mutableStateOf<LibraryDefinition?>(null) }
    val close = { form.dialog = "" }
    LibraryDialog("라이프사이클 선택", close) {
        val definition = detail
        if (definition == null) LoadContent(list) { items ->
            if (items.isEmpty()) LibraryHint("저장된 정의가 없습니다. 연결 없이 문서를 만들 수 있습니다.")
            items.forEach { item ->
                LibraryButton("${item.name} · ${libraryLabel(item.builtIn, item.scope)}", form.lifecycle?.id == item.id) { detail = item }
            }
        } else {
            LibraryButton("‹ 정의 목록으로") { detail = null }
            Text(definition.name)
            definition.states.forEach {
                Text(it.name + if (it.id == definition.startStateId) " · 시작 상태" else "")
                LibraryHint(it.meaning)
            }
            LibraryButton("이 정의로 시작", true) { form.lifecycle = definition; close() }
        }
        LibraryButton("취소", click = close)
    }
}

@Composable
private fun TemplateOption(name: String, hint: String?, selected: Boolean, enabled: Boolean, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val border = if (selected) colors.primary else colors.outlineVariant
    val background = if (selected) colors.primary.copy(alpha = .09f) else colors.surface
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).border(1.dp, border, shape).background(background, shape)
        .clickable(enabled = enabled, onClick = choose).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RadioButton(selected, null, modifier = Modifier.size(16.dp), enabled = enabled)
        Column {
            Text(name, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp)
            if (hint != null) Text(hint, fontSize = 12.sp, lineHeight = 16.sp, color = colors.onSurfaceVariant)
        }
    }
}

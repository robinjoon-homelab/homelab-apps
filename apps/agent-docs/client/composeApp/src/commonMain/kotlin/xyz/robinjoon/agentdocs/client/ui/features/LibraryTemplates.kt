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
import xyz.robinjoon.agentdocs.client.editor.DocumentEditor
import xyz.robinjoon.agentdocs.client.editor.EditorHost
import xyz.robinjoon.agentdocs.client.editor.DocLinkSuggestion
import kotlinx.coroutines.CancellationException
import xyz.robinjoon.agentdocs.client.editor.media.MediaContext
import xyz.robinjoon.agentdocs.client.editor.media.MediaPending
import kotlin.uuid.Uuid
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

internal data class TemplateAction(val mode: String, val item: LibraryTemplate)
private val blank = LibraryTemplate("", "", 0, false)

@Composable
internal fun LibraryTemplates(context: LibraryContext) {
    val list = rememberLoad(context.slug) { context.store.libraryTemplates(context.slug) }
    var action by remember { mutableStateOf<TemplateAction?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val selected = action
    val close = { action = null }
    if (selected == null || selected.mode in setOf("view", "create")) {
        LibraryPage(36, scroll) {
            TemplateHeading(context) { saved = null; action = TemplateAction("new", blank) }
            saved?.let { Text("‘$it’ 템플릿을 저장했습니다.") }
            LoadContent(list) { items ->
                for (builtIn in listOf(true, false)) {
                    TemplateSection(context, builtIn, items.filter { it.builtIn == builtIn }) {
                        saved = null
                        action = it
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
    if (selected == null) return
    if (selected.mode == "create") {
        LibraryCreationDialog(context.app, NewDocumentRequest(context.slug), selected.item.id, close)
    } else TemplateDetails(context, selected, close) {
        saved = it.name
        list.reload()
        close()
    }
}

@Composable
internal fun TemplateHeading(context: LibraryContext, create: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Column {
            LibraryHint("${context.space.name} / 라이브러리")
            LibraryHeading("템플릿")
            Spacer(Modifier.height(4.dp))
            LibraryHint("일반 문서처럼 작성한 본문을 템플릿으로 저장해 새 문서에 사용합니다.")
        }
        if (context.editable) LibraryButton("새 템플릿 만들기", primary = true, click = create)
    }
}

@Composable
internal fun TemplateSection(
    context: LibraryContext,
    builtIn: Boolean,
    items: List<LibraryTemplate>,
    choose: (TemplateAction) -> Unit,
) {
    Text(if (builtIn) "기본 제공" else "사용자 정의", fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))
    if (items.isEmpty()) {
        LibraryHint("표시할 템플릿이 없습니다.")
        return
    }
    Column(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)).padding(1.dp)) {
        items.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider()
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.padding(end = 20.dp)) {
                    Text(item.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 24.sp)
                    LibraryHint(libraryLabel(item.builtIn, item.scope), true)
                }
                TemplateButtons(context, item, choose)
            }
        }
    }
}

@Composable
private fun TemplateButtons(context: LibraryContext, item: LibraryTemplate, choose: (TemplateAction) -> Unit) {
    LibraryActions {
        LibraryButton("본문 보기", small = true) { choose(TemplateAction("view", item)) }
        if (context.canEdit(item.builtIn, item.scope)) {
            LibraryButton("본문 편집", small = true) { choose(TemplateAction("edit", item)) }
        }
        if (context.editable) {
            LibraryButton("이 템플릿 복제", small = true) { choose(TemplateAction("copy", item)) }
            LibraryButton("이 템플릿으로 새 문서", small = true) { choose(TemplateAction("create", item)) }
        }
    }
}

@Composable
private fun TemplateDetails(
    context: LibraryContext,
    action: TemplateAction,
    close: () -> Unit,
    saved: (LibraryTemplate) -> Unit,
) {
    val item = action.item
    val load = rememberLoad(item) {
        if (item == blank) blank else context.store.libraryTemplate(context.slug, item.id, item.version)
    }
    val source = load.value
    if (source == null) {
        LibraryDialog("템플릿 본문", close) {
            LoadContent(load) {}
            LibraryButton("목록으로 돌아가기", click = close)
        }
    } else if (action.mode == "view" || !context.editable ||
        (action.mode == "edit" && !context.canEdit(source.builtIn, source.scope))) {
        LibraryPreview(context, source, "목록으로 돌아가기", close)
    } else {
        val draft = if (action.mode == "copy") blank.copy(name = "${source.name} 사본", blocks = source.blocks) else source
        TemplateEditor(context, draft, close, saved)
    }
}

@Composable
internal fun LibraryPreview(context: LibraryContext, item: LibraryTemplate, label: String, close: () -> Unit, extra: @Composable () -> Unit = {}) {
    LibraryDialog("본문 미리보기", close, 820, footer = {
        LibraryActions {
            LibraryButton(label, click = close)
            extra()
        }
    }) {
        Column(Modifier.padding(horizontal = 10.dp)) {
            Text(item.name.ifBlank { "새 템플릿" }, fontSize = 25.sp, lineHeight = 32.5.sp, fontWeight = FontWeight.Bold)
            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            LibraryBody(context, item, 500)
        }
    }
}

@Composable
private fun editorDocument(context: LibraryContext, item: LibraryTemplate, permission: String): ClientDocument {
    // 템플릿 첨부는 저장된 문서 ID 없이 스페이스에서 읽는다.
    val id = remember(context.slug, item.id) { "template-${Uuid.random()}" }
    return ClientDocument(ClientSummary(id, context.slug, "", item.name), 0, 0, permission, item.blocks)
}

@Composable
internal fun LibraryBody(context: LibraryContext, item: LibraryTemplate, height: Int) {
    if (item.blocks.isEmpty()) {
        LibraryHint("본문 없이 시작합니다.")
        return
    }
    val document = editorDocument(context, item, "read")
    MediaContext(context.app, document) {
        DocumentEditor(document.id, item.blocks, {}, Modifier.fillMaxWidth().height(height.dp),
            readOnly = true, host = templateHost(context))
    }
}

@Composable
private fun templateHost(context: LibraryContext) = remember(context) {
    EditorHost(
        onMessage = context.app::message,
        onOpenDocument = { context.app.navigate(Route.Document(it)) },
        searchDocuments = { query ->
            try {
                context.store.searchTitles(query).map {
                    DocLinkSuggestion(it.id, it.title, context.app.space(it.space)?.name ?: it.space)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                emptyList()
            }
        },
    )
}

@Composable
private fun TemplateTitle(title: TextFieldState, busy: Boolean) {
    Spacer(Modifier.height(20.dp))
    val style = MaterialTheme.typography.headlineLarge
    BasicTextField(title, Modifier.fillMaxWidth().semantics { contentDescription = "템플릿 이름" },
        enabled = !busy, lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
        decorator = { inner ->
            Box {
                if (title.text.isEmpty()) Text("템플릿 이름", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                inner()
            }
        })
    Spacer(Modifier.height(10.dp))
    LibraryHint("템플릿 편집", true)
    Spacer(Modifier.height(24.dp))
}

@Composable
internal fun TemplateEditor(
    context: LibraryContext,
    initial: LibraryTemplate,
    close: () -> Unit,
    saved: (LibraryTemplate) -> Unit,
) {
    var draft by remember { mutableStateOf(initial) }
    val title = rememberTextFieldState(initial.name)
    var preview by remember { mutableStateOf(false) }
    var latest by remember { mutableStateOf(false) }
    var conflict by remember { mutableStateOf(false) }
    val action = libraryAction()
    val media = remember { MediaPending() }
    val document = editorDocument(context, draft, "edit")
    val busy = action.pending
    fun save() = action.run {
        try {
            check(media.awaitReady()) { "손그림을 먼저 저장하거나 취소하고 첨부를 확인하세요." }
            saved(context.store.saveLibraryTemplate(context.slug, draft.copy(name = title.text.toString()), action.operation))
        } catch (_: ClientConflict) {
            conflict = draft.id.isNotEmpty()
            action.error = "저장본이 변경되었습니다. 최신 저장본을 확인해 주세요."
        }
    }
    MediaContext(context.app, document, media) {
        DocumentEditor(document.id, draft.blocks, { draft = draft.copy(blocks = it) },
            Modifier.fillMaxSize(), readOnly = busy, host = templateHost(context), header = {
                Column(Modifier.fillMaxWidth()) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        LibraryHint("${context.space.name} / 라이브러리 / 템플릿 / 본문 편집", true)
                        LibraryActions {
                            LibraryButton("목록", small = true, enabled = !busy, click = close)
                            LibraryButton("본문 미리보기", small = true) { preview = true }
                            LibraryButton(if (busy) "저장 중…" else "템플릿 저장", true, true, !busy && !conflict, ::save)
                        }
                    }
                    TemplateTitle(title, busy)
                    LibraryScope(draft.scope, context.app.owner && draft.id.isEmpty(), busy) { draft = draft.copy(scope = it) }
                    if (draft.scope == "global") LibraryHint("공유할 수 없는 첨부나 링크는 교체해 주세요.", true)
                    LibraryError(action)
                    if (conflict) LibraryButton("최신 저장본 보기") { latest = true }
                    Spacer(Modifier.height(24.dp))
                }
            })
    }
    if (preview) LibraryPreview(context, draft.copy(name = title.text.toString().trim()), "편집으로 돌아가기", { preview = false })
    if (latest) LibraryLatest(context, draft.id, { latest = false }) {
        draft = draft.copy(version = it.version)
        conflict = false
        action.error = null
        latest = false
    }
}

@Composable
internal fun LibraryLatest(context: LibraryContext, id: String, close: () -> Unit, select: (LibraryTemplate) -> Unit) {
    val latest = rememberLoad(id) { context.store.libraryTemplate(context.slug, id) }
    LibraryDialog("최신 저장본", close, 820) {
        LoadContent(latest) { item ->
            Text(item.name)
            LibraryBody(context, item, 450)
            LibraryHint("이 저장본으로 바뀐 내용을 확인한 뒤 내 편집본을 저장할 수 있습니다.", true)
            LibraryButton("이 판본을 기준으로 사용", primary = true) { select(item) }
        }
        LibraryButton("편집으로 돌아가기", click = close)
    }
}

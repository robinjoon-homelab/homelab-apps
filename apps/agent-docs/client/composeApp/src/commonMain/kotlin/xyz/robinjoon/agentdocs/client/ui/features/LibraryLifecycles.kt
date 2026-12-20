package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.common.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester

internal data class DefinitionView(val mode: String, val id: String, val selected: String) {
    companion object {
        fun parse(route: Route.Feature): DefinitionView {
            val path = route.id.orEmpty().split(':')
            if (route.key == "board") return DefinitionView("board", path.first(), path.getOrNull(1).orEmpty())
            if (path.size == 1) return DefinitionView("detail", path.first(), "")
            return DefinitionView(path.first(), path[1], path.getOrNull(2).orEmpty())
        }
    }
}

@Composable
internal fun LibraryLifecycles(context: LibraryContext, route: Route.Feature) {
    val view = DefinitionView.parse(route)
    val list = rememberLoad(context.slug) { context.store.libraryDefinitions(context.slug) }
    LibraryPage(16) {
        Row(Modifier.padding(bottom = 26.dp)) {
            Text(context.space.name, Modifier.clickable { context.app.navigate(Route.Space(context.slug)) },
                fontSize = 13.sp, lineHeight = 20.8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LibraryHint(" / 라이브러리 / ", true)
            Text("라이프사이클", Modifier.clickable { context.open() }, fontSize = 13.sp,
                lineHeight = 20.8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (view.mode == "board") LibraryHint(" / 문서 보드", true)
            if (view.mode in listOf("edit", "copy", "new")) LibraryHint(" / 정의 편집", true)
        }
        when {
            view.mode == "new" && context.editable -> LibraryDefinitionEditor(context, LibraryDefinition())
            view.id.isEmpty() -> DefinitionList(context, list)
            view.mode == "board" -> DefinitionBoard(context, view, list)
            else -> DefinitionDetails(context, view)
        }
    }
}

@Composable
internal fun DefinitionList(context: LibraryContext, list: LoadHandle<List<LibraryDefinition>>) {
    FlowRow(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically) {
        LibraryHeading("라이프사이클")
        if (context.editable) LibraryButton("새 정의 만들기", true) { context.open("new::") }
    }
    LoadContent(list) { definitions ->
        if (definitions.isEmpty()) LibraryHint("라이프사이클 정의가 없습니다.")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            definitions.forEach { definition ->
                LibraryPanel {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth >= 700.dp) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Box(Modifier.weight(1f)) { DefinitionName(context, definition) }
                            DefinitionLinks(context, definition, "보드 열기")
                        } else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            DefinitionName(context, definition)
                            DefinitionLinks(context, definition, "보드 열기")
                        }
                    }
                }
            }
        }
    }
}

private fun LibraryDefinition.caption() = "${libraryLabel(builtIn, scope)} · 시작 상태 · ${start?.name.orEmpty()}"

@Composable
private fun DefinitionName(context: LibraryContext, definition: LibraryDefinition) {
    Column {
        Text(definition.name, Modifier.clickable { context.open("detail:${definition.id}:") },
            fontSize = 18.sp, lineHeight = 23.4.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        LibraryHint(definition.caption())
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            definition.states.forEach { state ->
                Text(state.name, Modifier.clickable { context.open("detail:${definition.id}:${state.id}") },
                    color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, lineHeight = 24.sp)
            }
        }
    }
}

@Composable
private fun DefinitionLinks(context: LibraryContext, definition: LibraryDefinition, board: String?, selected: String = "") {
    LibraryActions {
        if (board != null) LibraryButton(board) { context.board(definition.id) }
        if (context.canEdit(definition.builtIn, definition.scope)) {
            LibraryButton("정의 편집") { context.open("edit:${definition.id}:$selected") }
        }
        if (context.editable) {
            LibraryButton(if (definition.builtIn) "이 예시 복제" else "정의 복제") { context.open("copy:${definition.id}:") }
        }
    }
}

@Composable
private fun DefinitionDetails(context: LibraryContext, view: DefinitionView) {
    val load = rememberLoad(view.id) { context.store.libraryDefinition(context.slug, view.id) }
    if (load.state is Load.Failed) LibraryButton("‹ 정의 목록") { context.open() }
    LoadContent(load) { definition ->
        when {
            view.mode == "edit" && context.canEdit(definition.builtIn, definition.scope) ->
                LibraryDefinitionEditor(context, definition, view.selected)
            view.mode == "copy" && context.editable ->
                LibraryDefinitionEditor(context, remember(definition) { definition.duplicate() })
            else -> DefinitionSummary(context, definition, view.selected)
        }
    }
}

@Composable
private fun DefinitionSummary(context: LibraryContext, definition: LibraryDefinition, selected: String) {
    LibraryButton("‹ 정의 목록") { context.open() }
    Spacer(Modifier.height(16.dp))
    LibraryHeading(definition.name)
    DefinitionLinks(context, definition, "문서 보드", selected)
    LibraryHint(definition.caption())
    HorizontalDivider(Modifier.padding(vertical = 16.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        definition.states.forEach { state ->
            val active = selected.ifEmpty { definition.startStateId } == state.id
            LibraryPanel(Modifier.clickable {
                context.app.replace(Route.Feature("lifecycles", context.slug, "detail:${definition.id}:${state.id}"))
            }, active) {
                Text(state.name + if (state.id == definition.startStateId) " · 시작" else "", fontWeight = FontWeight.Bold)
                LibraryHint(state.meaning)
            }
        }
    }
}

@Composable
private fun Modifier.libraryFocus(selected: Boolean): Modifier {
    if (!selected) return this
    val scroll = remember { BringIntoViewRequester() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) {
        withFrameNanos {}
        focus.requestFocus()
        scroll.bringIntoView()
    }
    return focusRequester(focus).bringIntoViewRequester(scroll)
}

@Composable
private fun DefinitionBoard(context: LibraryContext, view: DefinitionView, list: LoadHandle<List<LibraryDefinition>>) {
    val load = rememberLoad(view.id) { context.store.libraryBoard(context.slug, view.id) }
    var moving by remember { mutableStateOf<LibraryCard?>(null) }
    if (load.state is Load.Failed) LibraryButton("정의 목록") { context.open() }
    LoadContent(load) { board ->
        val definition = board.definition
        FlowRow(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            LibraryHeading("${definition.name} 문서 보드")
            DefinitionLinks(context, definition, null)
        }
        LibraryHint("이 정의에 연결된 문서 중 내가 볼 수 있는 문서 ${board.cards.size}개")
        Spacer(Modifier.height(28.dp))
        LibraryHint("라이프사이클")
        Spacer(Modifier.height(10.dp))
        if (list.value == null) LoadContent(list) {}
        LibraryActions {
            (list.value ?: listOf(definition)).forEach {
                LibraryButton("${it.name} · ${libraryLabel(it.builtIn, it.scope)}", it.id == view.id) { context.board(it.id) }
            }
            LibraryButton("정의 목록") { context.open() }
        }
        HorizontalDivider(Modifier.padding(vertical = 24.dp))
        BoardColumns(context, board, view.selected) { moving = it }
        moving?.let { card ->
            LibraryMove(context.store, card, definition, { moving = null }) {
                val fresh = context.store.libraryBoard(context.slug, view.id)
                load.state = Load.Ready(fresh)
                fresh.cards.find { it.id == card.id }?.let { it.copy(editable = it.editable ?: context.editable) to fresh.definition }
            }
        }
    }
}

@Composable
internal fun BoardColumns(context: LibraryContext, board: LibraryBoard, selected: String, move: (LibraryCard) -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val height = with(LocalDensity.current) { window.height.toDp() }
    val phone = with(LocalDensity.current) { window.width.toDp() <= 600.dp }
    val colors = LocalWebColors.current
    val shape = RoundedCornerShape(10.dp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = board.definition.states.size.coerceIn(1, 3)
        val width = if (phone && count > 1) maxWidth * .82f else maxOf(230.dp, (maxWidth - 16.dp * (count - 1)) / count)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 16.dp)) {
            board.definition.states.forEach { state ->
                val cards = board.cards.filter { it.stateId == state.id }
                Column(Modifier.width(width).heightIn(min = (height * .55f).coerceIn(320.dp, 500.dp))
                    .background(colors.surface, shape).border(1.dp, colors.line, shape).padding(15.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(state.name, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        WebBadge(cards.size.toString(), BadgeTone.NEUTRAL)
                    }
                    Spacer(Modifier.height(12.dp))
                    LibraryHint(state.meaning)
                    HorizontalDivider(Modifier.padding(top = 18.dp, bottom = 14.dp))
                    if (cards.isEmpty()) LibraryHint("이 상태의 문서가 없습니다.")
                    Column(Modifier.heightIn(max = (height * .42f).coerceIn(230.dp, 440.dp)).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        cards.forEach { card ->
                            BoardCard(context, board.definition, card, card.id == selected, move)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardCard(context: LibraryContext, definition: LibraryDefinition, card: LibraryCard, selected: Boolean, move: (LibraryCard) -> Unit) {
    val colors = LocalWebColors.current
    val shape = RoundedCornerShape(6.dp)
    Column(Modifier.fillMaxWidth().heightIn(min = 52.dp).background(colors.paper, shape)
        .border(1.dp, if (selected) colors.focus else colors.line, shape).padding(1.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(card.title.ifBlank { "제목 없는 문서" }, Modifier.weight(1f).libraryFocus(selected).clickable {
                context.app.replace(Route.Feature("board", context.slug, "${definition.id}:${card.id}"))
                context.app.navigate(Route.Document(card.id))
            }.padding(horizontal = 12.dp, vertical = 10.dp), fontWeight = FontWeight.SemiBold)
            if ((card.editable ?: context.editable) && definition.states.size > 1) {
                LibraryButton("상태 이동", small = true) { move(card.copy(editable = true)) }
                Spacer(Modifier.width(5.dp))
            }
        }
        card.excerpt?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = colors.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

package xyz.robinjoon.agentdocs.client.ui.features

import agent_docs_client.composeapp.generated.resources.Res
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import kotlin.uuid.Uuid
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.flow.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors
import xyz.robinjoon.agentdocs.client.ui.document.DocumentMeta
import xyz.robinjoon.agentdocs.client.ui.document.MetaDialog

@Composable
fun FlowScreen(state: AppState, route: Route.Feature) {
    key(route, state.session) {
        val id = route.id
        if (id == null) NewFlow(state, route.space.orEmpty()) else OpenFlow(state, route, id)
    }
}

@Composable
private fun OpenFlow(state: AppState, route: Route.Feature, id: String) {
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<FlowSession?>(null) }
    var error by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        error = ""
        try {
            val templates = Json.parseToJsonElement(Res.readBytes("files/FlowWireTemplates.json").decodeToString()).jsonObject
            val tokens = Json.parseToJsonElement(Res.readBytes("files/FlowTokens.json").decodeToString()).jsonObject
            val doc = state.store.openFlow(id.substringBefore('?'))
            session = FlowSession(state, doc, templates, scope, route.key == "design", id.substringAfter('?', ""), tokens)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "화면 흐름을 불러오지 못했습니다."
        }
    }
    session?.let { FlowBody(it) } ?: Column(Modifier.padding(28.dp)) {
        if (error.isEmpty()) CircularProgressIndicator() else {
            Text(error)
            FlowButton("다시 시도") { retry++ }
            FlowButton("뒤로") { state.back() }
        }
    }
}

@Composable
private fun NewFlow(app: AppState, space: String) {
    var title by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    var prefix by remember { mutableStateOf("M") }
    var frame by remember { mutableStateOf("phone") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val blocks = remember(frame, prefix) { newFlow(frame, prefix) }
    val operation = remember(title, path, blocks) { Uuid.random().toString() }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) app.back() },
        title = { Text("새 화면 흐름 문서") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowInput("제목", title, enabled = !busy) { title = it }
                FlowInput("경로", path, enabled = !busy) { path = it }
                Text("기본 기기 틀")
                FlowMenu(flowFrames.getValue(frame).label, flowFrames.mapValues { it.value.label }, !busy) { frame = it }
                FlowInput("화면 ID 접두어", prefix, enabled = !busy) { input ->
                    prefix = input.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(4)
                }
                Text("새 문서에는 " + blocks.last().design.str("code") + " 하나가 들어 있습니다.")
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { FlowButton("취소", enabled = !busy) { app.back() } },
        confirmButton = {
            FlowButton("만들기", true, !busy && title.isNotBlank() && path.isNotBlank() && app.space(space)?.canEdit == true) {
                busy = true
                scope.launch {
                    try {
                        val doc = app.store.createFlow(space, title, path, blocks, operation)
                        app.launch { app.refreshDocuments(space) }
                        app.replace(Route.Feature("design", space, doc.id))
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        error = failure.message ?: "문서를 만들지 못했습니다."
                    } finally {
                        busy = false
                    }
                }
            }
        },
    )
}

@Composable
internal fun FlowBody(session: FlowSession) {
    CompositionLocalProvider(
        LocalContentColor provides LocalWebColors.current.ink,
        LocalTextStyle provides LocalTextStyle.current.copy(lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
            androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
        )),
    ) { FlowContent(session) }
}

@Composable
private fun FlowContent(session: FlowSession) = with(session) {
    val colors = LocalWebColors.current
    val copy = rememberCopyLink()
    val scene = remember(blocks, scope, preview) { scene() }
    LaunchedEffect(session) {
        if (!app.isLocal) loadThreads(initial = true)
        if (!app.isLocal) observe()
    }
    var favorite by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(session, document.title, document.path) {
        val summary = document.header.summary
        app.openDocument = summary
        app.currentSpace = summary.space
        app.revealInTree(summary)
    }
    LaunchedEffect(session) {
        if (!app.isLocal) try {
            app.store.recordView(document.id)
            favorite = app.store.isFavorite(document.id)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            favorite = null
        }
    }
    var metadata by remember { mutableStateOf(false) }
    var confirmReload by remember { mutableStateOf(false) }
    if (confirmReload) AlertDialog(
        onDismissRequest = { confirmReload = false },
        title = { Text("현재 초안을 버리고 최신 내용을 여시겠어요?") },
        text = { Text("초안이 필요하면 취소하고 먼저 복사하세요.") },
        dismissButton = { FlowButton("취소") { confirmReload = false } },
        confirmButton = { FlowButton("최신 내용 열기") { confirmReload = false; reloadLatest() } },
    )
    if (metadata && document.editable) MetaDialog(DocumentMeta.of(document.header), onApply = { fields ->
        session.run {
            val header = document.header
            updateHeader(header.copy(summary = header.summary.copy(title = fields.title, path = fields.path),
                status = fields.status, tags = fields.tags, assignee = fields.assignee))
            metadata = false
        }
    }, onDismiss = { metadata = false })
    LaunchedEffect(blocks) {
        if (dirty) {
            delay(1200)
            coroutine.launch { save() }
        }
    }
    DisposableEffect(session) {
        val guard = InputGuard(
            save = { closeRevision() },
            startSave = { app.launch { save() } },
            problem = { error.ifBlank { "저장되지 않은 화면 흐름이 있습니다." } },
            copy = { copy(JsonArray(blocks).toString()) },
        )
        app.inputGuard = guard
        onDispose {
            if (app.inputGuard === guard) app.inputGuard = null
            if (app.openDocument?.id == document.id) app.openDocument = null
        }
    }
    if (!revoked) Column(Modifier.fillMaxSize().background(colors.paper).verticalScroll(rememberScrollState()).onPreviewKeyEvent {
        shift = it.isShiftPressed
        alt = it.isAltPressed
        if (editing && it.type == KeyEventType.KeyDown && (it.isMetaPressed || it.isCtrlPressed) && it.key == Key.Z) {
            history(!it.isShiftPressed)
            true
        } else false
    }) {
        FlowHeader(session, favorite, toggleFavorite = {
            val next = favorite != true
            session.run {
                app.store.favorite(document.id, next)
                favorite = next
            }
        }, showMetadata = { metadata = true })
        if (conflict) FlowBar {
            Text("다른 변경이 있어 저장을 멈췄습니다.", color = MaterialTheme.colorScheme.error)
            if (dirty) FlowButton("초안 복사") {
                app.message(if (copy(JsonArray(blocks).toString())) "초안을 복사했습니다." else "복사하지 못했습니다.")
            }
            FlowButton("최신 내용 열기", enabled = !busy) { if (dirty) confirmReload = true else reloadLatest() }
        }
        document.warnings.forEach { Text(it, Modifier.padding(8.dp), color = colors.muted) }
        if (error.isNotBlank()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        HorizontalDivider(color = colors.line)
        FlowStrip(session)
        HorizontalDivider(color = colors.line)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 860.dp) {
                Row(Modifier.fillMaxWidth().height(800.dp)) {
                    Box(Modifier.weight(1f)) { FlowCanvas(session, scene) }
                    if (panel) FlowInspector(session, scene, Modifier.width(380.dp).fillMaxHeight())
                }
            } else Column {
                Box(Modifier.fillMaxWidth().height(800.dp)) { FlowCanvas(session, scene) }
                if (panel) FlowInspector(session, scene, Modifier.fillMaxWidth().heightIn(max = 800.dp))
            }
        }
    }
    if (revoked) Column(Modifier.padding(28.dp)) {
        Text("문서 접근 권한이 사라졌습니다.")
        FlowButton("뒤로") { app.back() }
    }
    historical?.takeUnless { revoked }?.let { viewer ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { historical = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(colors.paper).padding(20.dp)) {
                FlowBar {
                    Text("당시 모습 · rev $historicalRevision")
                    FlowButton("현재로 돌아가기") { historical = null }
                }
                FlowCanvas(viewer, remember(viewer, viewer.scope) { viewer.scene() })
            }
        }
    }
    if (app.pendingLeave != null) AlertDialog(
        onDismissRequest = { app.stay() },
        title = { Text("저장하지 못했습니다") },
        text = { Text(error.ifBlank { "저장되지 않은 변경이 있습니다." }) },
        confirmButton = { FlowButton("계속 편집") { app.stay() } },
        dismissButton = { FlowButton("변경 버리고 나가기") { app.forceLeave() } },
    )
}

@Composable
private fun FlowStrip(session: FlowSession) = with(session) {
    val index = screens.indexOf(screen)
    val scroll = rememberLazyListState()
    val colors = LocalWebColors.current
    val commentsByScreen = remember(blocks, details) {
        val owners = blocks.associate { it.flowId to it.design.str("screen", it.design.flowId) }
        threads.filter { it.status != "resolved" }.groupingBy { owners[it.blockId] }.eachCount()
    }
    LaunchedEffect(index) {
        val layout = snapshotFlow { scroll.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
        val tab = layout.visibleItemsInfo.firstOrNull { it.index == index }
        if (tab == null || tab.offset < 0 || tab.offset + tab.size > layout.viewportEndOffset) scroll.scrollToItem(index)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        fun next(delta: Int) {
            screens.getOrNull(index + delta)?.let { go(FlowFocus(FlowScope(it.design.flowId))) }
        }
        Box(Modifier.size(30.dp).border(1.dp, colors.line, RoundedCornerShape(8.dp))
            .clickable(enabled = index > 0, role = Role.Button) { next(-1) }, contentAlignment = Alignment.Center) {
            FlowGlyph("left", if (index > 0) colors.ink else colors.line, "이전 화면")
        }
        LazyRow(Modifier.weight(1f), state = scroll, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(screens, key = { it.flowId }) { block ->
                val count = commentsByScreen[block.design.flowId] ?: 0
                val picked = block == screen
                val shape = RoundedCornerShape(8.dp)
                Row(Modifier.height(34.dp).clip(shape).border(1.dp, if (picked) colors.ink else colors.line, shape)
                    .background(if (picked) colors.ink else colors.paper).clickable(role = Role.Tab) {
                        go(FlowFocus(FlowScope(block.design.flowId)))
                    }.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(block.design.str("code"), color = if (picked) colors.paper else colors.muted, fontSize = 11.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, lineHeight = 18.sp)
                    Text(block.design.str("name"), color = if (picked) colors.paper else colors.ink,
                        fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 20.sp)
                    if (count > 0) Text(count.toString(), Modifier.background(colors.markActive, RoundedCornerShape(12.dp)).padding(horizontal = 6.dp),
                        fontSize = 11.sp, color = colors.ink)
                }
            }
            if (editing) item {
                FlowMenu("＋ 화면 추가", mapOf("screen" to "화면", "note" to "글 페이지")) { key ->
                    val next = blocks.addScreen(scope.screen, key == "note")
                    val added = next.models("screen").first { it !in screens }
                    change(next, FlowFocus(FlowScope(added.design.flowId)))
                }
            }
        }
        Box(Modifier.size(30.dp).border(1.dp, colors.line, RoundedCornerShape(8.dp))
            .clickable(enabled = index < screens.lastIndex, role = Role.Button) { next(1) }, contentAlignment = Alignment.Center) {
            FlowGlyph("right", if (index < screens.lastIndex) colors.ink else colors.line, "다음 화면")
        }
        if (states.isNotEmpty()) {
            Text("상태", color = colors.muted, fontSize = 12.sp)
            var open by remember { mutableStateOf(false) }
            Box {
                Row(Modifier.widthIn(min = 100.dp, max = 192.dp).height(28.dp).border(1.dp, colors.edge, RoundedCornerShape(5.dp))
                    .clickable(role = Role.DropdownList) { open = true }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state?.design?.str("name") ?: "기본 상태", Modifier.weight(1f), maxLines = 1, fontSize = 12.sp, color = colors.ink)
                    FlowGlyph("chevron-down", colors.ink)
                }
                DropdownMenu(open, onDismissRequest = { open = false }) {
                    val choices = mapOf("" to "기본 상태") + states.associate { it.design.flowId to it.design.str("name") }
                    choices.forEach { (id, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { open = false; go(FlowFocus(scope.copy(state = id))) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun FlowBar(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
internal fun FlowButton(text: String, active: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalWebColors.current
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.heightIn(min = 34.dp).clip(shape).background(if (active) colors.ink else colors.paper)
        .border(1.dp, if (active) colors.ink else colors.line, shape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
        val tint = if (!enabled) colors.muted.copy(alpha = .6f) else if (active) colors.paper else colors.ink
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (text == "보기" || text == "편집") FlowGlyph(if (text == "보기") "eye" else "edit", tint)
            Text(text, color = tint, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
internal fun FlowMenu(label: String, choices: Map<String, String>, enabled: Boolean = true, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FlowButton("$label  ▾", enabled = enabled) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            choices.forEach { (key, value) ->
                DropdownMenuItem(text = { Text(value) }, onClick = { open = false; choose(key) })
            }
        }
    }
}

@Composable
internal fun FlowInput(label: String, value: String, multiline: Boolean = false, enabled: Boolean = true, edit: (String) -> Unit) {
    val colors = LocalWebColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontSize = 12.sp, color = colors.muted)
        BasicTextField(value, edit, Modifier.fillMaxWidth().border(1.dp, colors.edge, RoundedCornerShape(6.dp))
            .padding(8.dp).heightIn(min = if (multiline) 76.dp else 20.dp), enabled = enabled,
            textStyle = LocalTextStyle.current.copy(color = colors.ink, fontSize = 14.sp, lineHeight = 21.sp),
            singleLine = !multiline, maxLines = if (multiline) 8 else 1)
    }
}

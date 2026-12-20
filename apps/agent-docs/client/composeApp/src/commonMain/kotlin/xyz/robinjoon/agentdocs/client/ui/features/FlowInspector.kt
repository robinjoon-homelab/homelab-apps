package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*
import xyz.robinjoon.agentdocs.client.flowQuery
import xyz.robinjoon.agentdocs.client.flowLocation
import xyz.robinjoon.agentdocs.client.flowThreads
import xyz.robinjoon.agentdocs.client.flowImage
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

private val modes = mapOf(
    "same" to "같은 화면", "page" to "페이지 이동", "sheet" to "시트", "sheetClose" to "시트 닫힘",
    "popup" to "팝업", "newWindow" to "새 창", "error" to "오류 표시",
)

@Composable
internal fun FlowInspector(session: FlowSession, scene: FlowScene, modifier: Modifier) = with(session) {
    val colors = LocalWebColors.current
    val layer = remember(scene, focus.target) { scene.root?.flatten()?.firstOrNull { it.target == focus.target } }
    val copy = rememberCopyLink()
    val threadsHere = session.here()
    val composer = remember { FocusRequester() }
    Column(modifier.background(colors.paper)) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowSegment {
                FlowTab(if (editing) "속성" else "설명", !comments) { comments = false }
                FlowTab("댓글 " + threadsHere.size, comments) { comments = true; loadThreads() }
            }
            Spacer(Modifier.weight(1f))
            if (document.commentable) Box(Modifier.size(28.dp).clickable { composer.requestFocus() }, contentAlignment = Alignment.Center) {
                FlowGlyph("plus", colors.muted, "댓글 쓰기")
            }
            Box(Modifier.size(28.dp).clickable { panel = false }, contentAlignment = Alignment.Center) {
                FlowGlyph("panel", colors.muted, "패널 접기")
            }
        }
        HorizontalDivider(color = colors.line)
        key(focus, comments, editing) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (focus.target != null) FlowButton("‹  " + screen.design.str("code") + " 화면으로") { select(null) }
                if (layer == null && !editing && !comments) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(screen.design.str("code"), Modifier.background(colors.ink, RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 1.dp),
                        fontSize = 11.sp, color = colors.paper, fontFamily = FontFamily.Monospace)
                    Text(if (state == null) "화면 설명" else "상태 설명", fontSize = 12.sp, color = colors.muted)
                }
                Text((state ?: screen).design.str("name") + (layer?.let { "  /  " + it.title } ?: ""),
                    fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
                if (comments) FlowComments(session)
                else {
                    when {
                        !editing -> Overview(session, layer)
                        focus.multiple.isNotEmpty() -> MultiProperties(session, scene)
                        layer == null -> ScreenProperties(session, scene)
                        else -> ElementProperties(session, layer)
                    }
                    FlowButton("설명 참조 복사") {
                        app.message(if (copy("[설명 보기](" + query() + ")")) "설명 참조를 복사했습니다." else "복사하지 못했습니다.")
                    }
                }
            }
        }
        if (document.commentable) Feedback(session, composer)
    }
}

internal fun FlowSession.query() = flowQuery(screen.flowId, state?.flowId, focus.target)

@Composable
private fun Overview(session: FlowSession, layer: FlowLayer?) = with(session) {
    val model = anchor.design
    val colors = LocalWebColors.current
    if (screen.design.str("frame") == "note") Text("글 페이지입니다. 본문은 가운데에 있습니다.")
    else FlowDescription(session, model.str("description").ifBlank { "설명 없음" })
    if (layer == null) {
        val visible = activeAnnotations
        val destinations = visible.values.flatMap { it.design.rows("actions") }.distinctBy { it["to"] }.mapNotNull { action ->
            val to = action.obj("to")
            val dest = screens.find { it.design.flowId == to.str("screen") }?.design ?: return@mapNotNull null
            val st = blocks.models("state").find { it.design.flowId == to.str("state") && it.design.str("screen") == dest.flowId }
            if ("state" in to && st == null || FlowScope(dest.flowId, st?.design?.flowId.orEmpty()) == scope) return@mapNotNull null
            action to (dest.str("code") + " " + (st?.design ?: dest).str("name"))
        }
        Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(8.dp)).padding(12.dp, 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val entry = model.str("entry").ifBlank { screen.design.str("entry").ifBlank { "설정되지 않음" } }
            Row {
                Text("진입", Modifier.width(74.dp), color = colors.muted, fontSize = 13.sp)
                Text(entry + if (state != null && model.str("entry").isBlank()) " (기본 화면 따름)" else "", fontSize = 13.sp)
            }
            Row {
                Text("다음 화면", Modifier.width(74.dp), color = colors.muted, fontSize = 13.sp)
                Column {
                    if (destinations.isEmpty()) Text("없음 (흐름의 끝)", fontSize = 13.sp)
                    destinations.forEach { (action, title) ->
                        Text(title, Modifier.clickable { follow(action) }.padding(vertical = 3.dp), color = colors.focus, fontSize = 12.sp)
                    }
                }
            }
        }
        Text("주요 요소 " + visible.size, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        if (visible.isEmpty()) Text("설명이 붙은 요소가 없습니다.", fontSize = 14.sp, color = colors.muted)
        visible.entries.forEachIndexed { index, (target, block) ->
            val count = threads.count { it.blockId == block.flowId && it.status != "resolved" }
            val desc = block.design.str("description")
            val hover = remember(target) { MutableInteractionSource() }
            val hovered by hover.collectIsHoveredAsState()
            DisposableEffect(hovered, target) {
                if (hovered) highlighted = target
                onDispose { if (highlighted == target) highlighted = null }
            }
            Row(Modifier.fillMaxWidth().hoverable(hover).background(if (hovered) colors.wash else Color.Transparent, RoundedCornerShape(8.dp))
                .clickable { select(target) }.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(20.dp).background(colors.focus, CircleShape), contentAlignment = Alignment.Center) {
                    Text((index + 1).toString(), fontSize = 11.sp, color = colors.paper, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text(block.design.str("name") + if (count > 0) "  · 댓글 $count" else "", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if (desc.isNotBlank()) Text(desc.take(60) + if (desc.length > 60) "…" else "", color = colors.muted, fontSize = 13.sp)
                }
            }
        }
    } else {
        val actions = model.rows("actions")
        if (actions.isNotEmpty()) Text("이동", fontWeight = FontWeight.Bold)
        actions.forEach { action ->
            val to = action.obj("to")
            val destination = screens.find { it.design.flowId == to.str("screen") }?.design
            val targetState = blocks.models("state").find { it.design.flowId == to.str("state") }
            val label = when {
                to.isEmpty() -> "같은 화면"
                destination == null -> "없는 화면"
                else -> destination.str("code") + " " + destination.str("name") + (targetState?.let { " · " + it.design.str("name") } ?: "")
            }
            FlowButton(action.str("when") + " · " + modes[action.str("mode")].orEmpty() + " · " + label,
                enabled = destination != null) { follow(action) }
        }
        (model["legacyStateNames"] as? JsonArray)?.forEach { Text(it.jsonPrimitive.content) }
    }
    here().filter { it.status != "resolved" }.forEach { thread ->
        thread.comments.firstOrNull()?.let { first -> FlowButton(first.author + "   " + first.body.take(60)) { comments = true } }
    }
}

@Composable
internal fun FlowDescription(session: FlowSession, text: String) {
    val link = Regex("""\[([^\]]+)]\(([^)]*\?flowScreen=[^)]*)\)""")
    val colors = LocalWebColors.current
    val dark = colors.paper.luminance() < .5f
    val accent = if (dark) Color(0xffa9c6ff) else Color(0xff1f3f8f)
    val wash = if (dark) Color(0xff202e46) else Color(0xffeef3fe)
    val design = remember(text, session.blocks, dark) {
        buildAnnotatedString {
            fun prose(value: String) {
                val parts = value.split("**")
                parts.forEachIndexed { index, part ->
                    withStyle(SpanStyle(fontWeight = if (index % 2 == 1) FontWeight.Bold else FontWeight.Normal)) {
                        append(part.replace("`", ""))
                    }
                }
            }
            var first = true
            for (line in text.lines()) {
                if (line.isBlank()) continue
                if (!first) append("\n")
                first = false
                val heading = line.startsWith("#")
                val content = line.trimStart('#').trim()
                if (heading) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("\n" + content) }
                    continue
                }
                var last = 0
                for (match in link.findAll(content)) {
                    prose(content.substring(last, match.range.first))
                    val href = match.groupValues[2]
                    val other = href.substringBefore('?').substringAfterLast('/').takeIf { it.isNotBlank() && it != session.document.id }
                    val style = TextLinkStyles(
                        style = SpanStyle(background = wash, color = accent, fontSize = 13.sp),
                        hoveredStyle = SpanStyle(textDecoration = TextDecoration.Underline),
                    )
                    withLink(LinkAnnotation.Clickable(href, style) {
                        if (other != null) {
                            val route = xyz.robinjoon.agentdocs.client.ui.routeForWebPath(href)
                            if (route != null) session.app.navigate(route)
                        } else {
                            val location = session.blocks.flowLocation(href)
                            if (location == null) session.error = "이 화면, 상태 또는 요소를 찾을 수 없습니다."
                            else session.go(FlowFocus(location.scope, location.target))
                        }
                    }) { append("\u00a0" + match.groupValues[1].replace(" ", "\u00a0").replace(Regex("(?<=[가-힣])(?=[가-힣])"), "\u2060") + "\u00a0") }
                    last = match.range.last + 1
                }
                prose(content.substring(last))
            }
        }
    }
    Text(design, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 23.8.sp, color = colors.ink)
}

@Composable
private fun ScreenProperties(session: FlowSession, scene: FlowScene) = with(session) {
    val model = (state ?: screen).design
    fun set(key: String, value: String) = change(blocks.modifyModel(model.flowId) { it.field(key, value) })
    FlowInput(if (state == null) "화면 이름" else "상태 이름", model.str("name")) { set("name", it) }
    FlowInput("진입 경로", model.str("entry")) { set("entry", it) }
    FlowInput("설명", model.str("description"), true) { set("description", it) }
    if (state == null) {
        val settings = blocks.first().design
        FlowInput("화면 ID 접두어 (문서 전체)", settings.str("idPrefix")) { raw ->
            val prefix = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(4)
            change(blocks.modifyModel(settings.flowId) { it.field("idPrefix", prefix) })
        }
        val frames = flowFrames.mapValues { it.value.label }
        FlowMenu("문서 기본 틀  " + frames[settings.str("frame")].orEmpty(), frames) { preset ->
            change(blocks.modifyModel(settings.flowId) { it.field("frame", preset) })
        }
        val frameChoices = mapOf("" to "문서 기본값") + flowFrames.mapValues { it.value.label } + ("custom" to "직접 입력")
        FlowMenu("기기 틀  " + frameChoices[scene.preset].orEmpty(), frameChoices, scene.preset != "note") { key ->
            val next = when (key) {
                "" -> null
                "custom" -> buildJsonObject { put("width", scene.frame.width); put("height", scene.frame.height) }
                else -> JsonPrimitive(key)
            }
            change(blocks.modifyModel(scope.screen) { it.field("frame", next) })
        }
        if (scene.preset != "note") FlowButton("＋ 상태 추가") {
            val next = blocks.addState(scope.screen, "새 상태 " + (states.size + 1))
            change(next, FlowFocus(scope.copy(state = next.last().design.flowId)))
        }
        FlowButton("화면 복제") {
            val (next, copy) = blocks.copyScreen(scope.screen)
            change(next, FlowFocus(copy))
        }
        val index = screens.indexOf(screen)
        FlowBar {
            FlowButton("앞으로", enabled = index > 0) { change(blocks.moveScreen(scope.screen, -1)) }
            FlowButton("뒤로", enabled = index < screens.lastIndex) { change(blocks.moveScreen(scope.screen, 1)) }
            DeleteButton("화면 삭제", screens.size > 1) {
                val next = blocks.removeScreen(scope.screen)
                change(next, FlowFocus(FlowScope(next.models("screen")[maxOf(0, index - 1)].design.flowId)))
            }
        }
    }
    if (scene.preset == "custom" || state != null) {
        for ((key, label) in mapOf("width" to "너비", "height" to "높이")) {
            val value = if (key == "width") scene.frame.width else scene.frame.height
            NumberField(label, value) { n ->
                change(blocks.modifyModel(model.flowId) { it.field("frame", it.obj("frame").field(key, JsonPrimitive(n))) })
            }
        }
    }
    Text("레이어", fontWeight = FontWeight.Bold)
    scene.root?.children?.forEach { layer -> FlowButton(layer.title) { select(layer.target) } }
}

@Composable
private fun ElementProperties(session: FlowSession, layer: FlowLayer) = with(session) {
    val node = layer.source
    val target = layer.target
    val annotation = selected?.design
    fun update(path: String, value: JsonElement) {
        try {
            change(scope.editNode(blocks, target, path, value))
        } catch (invalid: IllegalArgumentException) {
            error = invalid.message ?: "이 요소를 편집할 수 없습니다."
        }
    }
    fun annotate(key: String, value: JsonElement) = change(scope.annotate(blocks, target, layer.title) { it.field(key, value) })
    FlowInput("요소 이름", annotation?.str("name") ?: layer.title) { annotate("name", JsonPrimitive(it)) }
    when {
        node["text"] is JsonPrimitive -> FlowInput("텍스트", node.str("text"), true) { update("text", JsonPrimitive(it)) }
        "text" in node.obj("library") -> FlowInput("표시할 글자", node.obj("library").str("text")) { update("library.text", JsonPrimitive(it)) }
        node.str("component").startsWith("wire:") -> FlowInput("표시할 글자", node.obj("inputs").str("value"), true) { update("inputs.value", JsonPrimitive(it)) }
    }
    if (node.kind == "image" || node.str("component") == "wire:image") {
        val files = rememberNativeFiles()
        FlowButton("이미지 올리기", enabled = !busy) {
            val current = blocks
            val location = focus
            session.run {
                val file = files.pick() ?: return@run
                val asset = app.store.flowImage(document, file.name, file.mediaType, file.bytes)
                check(location == focus && current == blocks && editing) { "편집 중 이미지가 바뀌었습니다. 다시 확인하세요." }
                if (node.kind == "image") update("asset", JsonPrimitive(asset))
                else change(scope.picture(blocks, target, layer.title, asset))
            }
        }
    }
    val part = node.obj("library")
    if (part.isNotEmpty()) {
        val definition = catalogs.obj("components").obj(part.str("component"))
        PartFields(definition, part.obj("props")) { name, value -> update("library.props.$name", value) }
    }
    if (node.kind == "instance") {
        val component = blocks.models("component").find { it.design.flowId == node.str("component") }
        val inputs = node.obj("inputs")
        component?.design?.rows("props")?.forEach { prop ->
            val field = prop.flowId
            val value = inputs.str(field, prop.str("initial"))
            val label = prop.str("name", field)
            val path = "inputs.$field"
            when (prop.str("type")) {
                "text" -> if (field != "value" || !node.str("component").startsWith("wire:")) {
                    FlowInput(label, value) { update(path, JsonPrimitive(it)) }
                }
                "choice" -> {
                    val choices = prop.rows("choices").associate { it.flowId to it.str("name", it.flowId) }
                    FlowMenu(label + "  " + choices[value].orEmpty(), choices) { update(path, JsonPrimitive(it)) }
                }
                "boolean" -> FlowButton(label, value == "true") { update(path, JsonPrimitive(value != "true")) }
                "list" -> if (field == "items") {
                    val rows = inputs.rows("items")
                    rows.forEachIndexed { index, item ->
                        FlowInput("항목 " + (index + 1), item.obj("fields").str("text")) {
                            val next = item.field("fields", item.obj("fields").field("text", it))
                            update(path, JsonArray(rows.toMutableList().apply { set(index, next) }))
                        }
                    }
                }
            }
        }
    }
    if (node.kind == "box" && node.obj("library").isEmpty()) {
        val layouts = mapOf("free" to "자유 배치", "column" to "세로 배치", "row" to "가로 배치")
        FlowMenu("배치  " + layouts[node.obj("layout").str("mode")].orEmpty(), layouts) {
            update("layout.mode", JsonPrimitive(it))
        }
        NumberField("간격", node.obj("layout").num("gap").toInt(), 0) { update("layout.gap", JsonPrimitive(it)) }
    }
    if (node.kind in setOf("box", "text", "shape")) {
        val path = if (node.kind == "text") "style.text.color" else "style.fill"
        val current = if (node.kind == "text") node.obj("style").obj("text").str("color") else node.obj("style").str("fill")
        var color by remember(current) { mutableStateOf(current) }
        FlowInput(if (node.kind == "text") "글자 색" else "채우기 색", color) { raw ->
            color = raw
            if (raw.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))) update(path, JsonPrimitive(raw))
        }
    }
    if (node.kind == "text") NumberField("글자 크기", node.obj("style").obj("text").num("size", 14f).toInt()) {
        update("style.text.size", JsonPrimitive(it))
    }
    val locked = layer.node.str("locked") == "true"
    FlowButton(if (locked) "위치 잠금 해제" else "위치 잠금", locked) { update("locked", JsonPrimitive(!locked)) }
    val visible = annotation != null && annotation.str("enabled") != "false"
    FlowButton("번호와 설명", visible) { annotate("enabled", JsonPrimitive(!visible)) }
    if (visible) FlowInput("설명", annotation.str("description"), true) { annotate("description", JsonPrimitive(it)) }
    for ((axis, label) in mapOf("x" to "너비", "y" to "높이")) {
        val position = node.obj("position").obj(axis)
        if ("start" in position && "end" !in position) NumberField(axis.uppercase(), position.num("start").toInt(), -16000) {
            update("position.$axis.start", JsonPrimitive(it))
        }
        val sizing = node.obj("size").obj(axis)
        val sizingModes = mapOf("fixed" to "고정 px", "percent" to "부모 비율 %", "fill" to "영역 채우기", "hug" to "내용에 맞춤")
        val mode = sizing.str("mode", "hug")
        FlowMenu(label + " · " + sizingModes[mode].orEmpty(), sizingModes, "end" !in position) { next ->
            var size = JsonObject(sizing - setOf("px", "percent")).field("mode", next)
            if (next == "fixed") size = size.field("px", JsonPrimitive(100))
            if (next == "percent") size = size.field("percent", JsonPrimitive(100))
            update("size.$axis", size)
        }
        if (mode == "fixed" || mode == "percent") {
            val key = if (mode == "fixed") "px" else "percent"
            NumberField(label, sizing.num(key).toInt()) { update("size.$axis.$key", JsonPrimitive(it)) }
        }
    }
    FlowActions(session, annotation?.rows("actions").orEmpty()) { annotate("actions", JsonArray(it)) }
    DeleteButton("요소 삭제") { change(scope.removeNode(blocks, target), FlowFocus(scope)) }
}

@Composable
private fun FlowActions(session: FlowSession, actions: FlowBlocks, edit: (FlowBlocks) -> Unit) {
    Text("누르면 가는 화면", fontWeight = FontWeight.Bold)
    actions.forEachIndexed { index, action ->
        fun replace(value: JsonObject) = edit(actions.toMutableList().apply { set(index, value) })
        val to = action.obj("to")
        val screens = session.screens.associate { it.design.flowId to it.design.str("code") + " " + it.design.str("name") }
        val states = session.blocks.models("state").filter { it.design.str("screen") == to.str("screen") }
            .associate { it.design.flowId to it.design.str("name") }
        FlowInput(if (index == 0) "첫 이동 조건" else "조건", action.str("when")) { replace(action.field("when", it)) }
        FlowMenu(modes[action.str("mode")].orEmpty(), modes) { replace(action.field("mode", it)) }
        FlowMenu(screens[to.str("screen")] ?: "목적 화면", mapOf("" to "목적지 없음") + screens) { dest ->
            replace(action.field("to", if (dest.isEmpty()) null else buildJsonObject { put("screen", dest) }))
        }
        if (states.isNotEmpty()) FlowMenu(states[to.str("state")] ?: "기본 상태", mapOf("" to "기본 상태") + states) {
            replace(action.field("to", to.field("state", if (it.isEmpty()) null else JsonPrimitive(it))))
        }
        FlowButton("이동 삭제") { edit(actions.filterIndexed { i, _ -> i != index }) }
    }
    FlowButton("＋ 이동 추가") { edit(actions + buildJsonObject { put("when", "누르면"); put("mode", "same") }) }
}

@Composable
private fun NumberField(label: String, n: Int, min: Int = 1, edit: (Int) -> Unit) {
    var text by remember(n) { mutableStateOf(n.toString()) }
    FlowInput(label, text) {
        text = it
        it.toIntOrNull()?.takeIf { value -> value in min..16000 }?.let(edit)
    }
}

@Composable
private fun DeleteButton(label: String, enabled: Boolean = true, remove: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    FlowButton(label, enabled = enabled) { confirm = true }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("$label 하시겠어요?") },
        confirmButton = { FlowButton("삭제") { confirm = false; remove() } },
        dismissButton = { FlowButton("취소") { confirm = false } })
}

@Composable
private fun FlowComments(session: FlowSession) = with(session) {
    var filter by remember { mutableStateOf("here") }
    val filters = mapOf("here" to "선택한 대상", "all" to "전체", "screenDeleted" to "삭제된 화면", "elementDeleted" to "삭제된 요소")
    FlowMenu(filters.getValue(filter), filters) { filter = it }
    val current = here().mapTo(mutableSetOf()) { it.id }
    val list = details.filter {
        when (filter) {
            "here" -> it.thread.id in current
            "all" -> it.target != "screenDeleted"
            else -> it.target == filter
        }
    }
    if (list.isEmpty()) Text("아직 댓글이 없습니다.")
    list.forEach { info ->
        val thread = info.thread
        val status = when (info.target) {
            "changed" -> "바뀜"
            "elementDeleted" -> "요소 삭제됨"
            "screenDeleted" -> "화면 삭제됨"
            else -> ""
        }
        if (status.isNotEmpty()) Text(status)
        if (thread.blockId != anchor.flowId && blocks.any { it.flowId == thread.blockId }) {
            FlowButton("현재 위치 보기") { openAnchor(info) }
        }
        if (info.revision != null) FlowButton("당시 모습 보기 · rev " + info.revision, enabled = !busy) { openHistorical(info) }
        thread.comments.forEach {
            Text(it.author, fontWeight = FontWeight.Bold)
            Text(it.body, fontSize = 14.sp, lineHeight = 22.sp)
        }
        if (document.commentable && thread.status != "resolved") {
            var reply by remember(thread.id) { mutableStateOf("") }
            FlowInput("답글", reply, true) { reply = it }
            FlowBar {
                FlowButton("답글 달기", enabled = !busy && reply.isNotBlank()) {
                    session.run {
                        app.store.reply(thread.id, reply)
                        reply = ""
                        details = app.store.flowThreads(document)
                    }
                }
                if (document.editable || thread.own) FlowButton("해결", enabled = !busy) {
                    session.run {
                        app.store.resolve(thread.id, true)
                        details = app.store.flowThreads(document)
                    }
                }
            }
        } else if (thread.status == "resolved") Text("해결됨")
        HorizontalDivider()
    }
}

@Composable
private fun MultiProperties(session: FlowSession, scene: FlowScene) = with(session) {
    val layers = scene.root?.flatten().orEmpty().filter { it.target in focus.multiple }
    Text("요소 " + layers.size + "개 선택", fontWeight = FontWeight.Bold)
    layers.forEach { Text(it.title, fontSize = 13.sp) }
    FlowMenu("정렬", mapOf("left" to "왼쪽", "centerX" to "가로 가운데", "right" to "오른쪽",
        "top" to "위쪽", "centerY" to "세로 가운데", "bottom" to "아래쪽"), layers.all { it.freeRect() != null }) {
        change(scope.align(blocks, layers, it))
    }
    val group = layers.map { it.node.str("group") }.distinct().singleOrNull().orEmpty()
    FlowButton(if (group.isBlank()) "묶기" else "묶음 풀기") {
        val value = if (group.isBlank()) JsonPrimitive(blocks.newFlowId()) else null
        change(layers.fold(blocks) { next, layer -> scope.editNode(next, layer.target, "group", value) })
    }
    FlowButton("선택 해제") { select(null) }
    DeleteButton("요소 삭제") {
        change(layers.fold(blocks) { next, layer -> scope.removeNode(next, layer.target) }, FlowFocus(scope))
    }
}

@Composable
private fun PartFields(definition: JsonObject, props: JsonObject, edit: (String, JsonElement) -> Unit) {
    definition.obj("props").forEach { (name, value) ->
        val field = value.jsonObject
        val label = field.str("label")
        val current = props.str(name)
        when (field.str("type")) {
            "enum" -> {
                val choices = field.rows("options").associate { it.str("value") to it.str("label") }
                FlowMenu(label + "  " + choices[current].orEmpty(), choices) { edit(name, JsonPrimitive(it)) }
            }
            "boolean" -> FlowButton(label, current == "true") { edit(name, JsonPrimitive(current != "true")) }
            "string" -> FlowInput(label, current) { edit(name, JsonPrimitive(it)) }
        }
    }
}

@Composable
private fun Feedback(session: FlowSession, composer: FocusRequester) = with(session) {
    val web = LocalWebColors.current
    val active = !busy && draft.isNotBlank() && !conflict
    val kind = when (anchor.design.kind) {
        "annotation" -> "요소"
        "state" -> "상태"
        else -> "화면"
    }
    HorizontalDivider(color = web.line)
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(screen.design.str("code") + " " + anchor.design.str("name") + " " + kind + "에 댓글",
            color = web.muted, fontSize = 12.sp, lineHeight = 20.sp, maxLines = 1)
        BasicTextField(draft, { draft = it }, Modifier.fillMaxWidth().height(56.dp)
            .border(1.dp, web.edge, RoundedCornerShape(6.dp)).padding(9.dp).focusRequester(composer)
            .onPreviewKeyEvent {
                if (active && it.type == KeyEventType.KeyDown && it.key == Key.Enter && (it.isCtrlPressed || it.isMetaPressed)) {
                    post()
                    true
                } else false
            }, textStyle = LocalTextStyle.current.copy(fontSize = 13.sp, lineHeight = 19.sp, color = web.ink),
            cursorBrush = SolidColor(web.ink), decorationBox = { editor ->
                Box {
                    if (draft.isEmpty()) Text("댓글을 남기세요. @로 멘션 (⌘Enter)", color = web.muted.copy(.72f), fontSize = 13.sp)
                    editor()
                }
            })
        Text("댓글", Modifier.align(Alignment.End).background(web.ink.copy(alpha = if (active) 1f else .35f), RoundedCornerShape(6.dp))
            .clickable(enabled = active) { post() }.padding(horizontal = 11.dp, vertical = 5.dp),
            color = web.paper, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.key.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

@Composable
internal fun FlowCanvas(session: FlowSession, scene: FlowScene) = with(session) {
    val colors = LocalWebColors.current
    val dark = colors.paper.luminance() < .5
    val dot = if (dark) Color(0xff45453f) else Color(0xffd3d2cc)
    var zoom by remember { mutableFloatStateOf(0f) }
    var numbers by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(if (dark) Color(0xff242422) else Color(0xfff3f2ef)).drawBehind {
        val step = 16.dp.toPx()
        for (x in 0..(size.width / step).toInt()) for (y in 0..(size.height / step).toInt()) {
            drawCircle(dot, 1.dp.toPx(), Offset((x + .5f) * step, (y + .5f) * step))
        }
    }) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowToolbar(session, scene.preset == "note", zoom, { zoom = it }, numbers) { numbers = !numbers }
            if (editing && scene.preset != "note") FlowBar {
                fun add(type: String) {
                    val parent = scene.root?.flatten()?.firstOrNull {
                        val library = it.source.obj("library").str("component")
                        it.target == focus.target && it.source.kind in setOf("box", "group") &&
                            library in setOf("", "hl-stack", "hl-grid", "hl-cluster", "wa-card")
                    }
                    val y = (parent ?: scene.root)?.children?.maxOfOrNull {
                        (it.node.obj("position").obj("y").num("start") + it.node.obj("size").obj("y").num("px") + 12).toInt()
                    } ?: -1
                    try {
                        val (next, target) = scope.addElement(blocks, type, templates, scene.frame, y, parent)
                        change(next, FlowFocus(scope, target))
                        panel = true
                        comments = false
                    } catch (failure: IllegalArgumentException) {
                        error = failure.message.orEmpty()
                    }
                }
                FlowMenu("＋ 요소 추가", flowWires, choose = ::add)
                val themed = "theme" in blocks.first().design
                FlowMenu("공통 부품", flowParts, themed, ::add)
                FlowMenu("기본 도형", flowShapes, themed, ::add)
                FlowMenu("레이어 추가", mapOf("plain-box" to "상자 추가", "plain-text" to "텍스트 추가"), choose = ::add)
                FlowButton("여러 개 선택", multiMode) { multiMode = !multiMode }
                FlowButton("전체 선택") {
                    selectMany(scene.root?.children.orEmpty().filter { it.freeRect() != null }.map { it.target }.toSet())
                }
            }
        }
        if (scene.preset == "note") {
            Column(Modifier.fillMaxSize().padding(24.dp).background(colors.paper).verticalScroll(rememberScrollState()).padding(28.dp)) {
                Text(screen.design.str("name"), fontSize = 24.sp)
                FlowDescription(session, screen.design.str("description"))
            }
        } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val phone = scene.preset.startsWith("phone")
            val tablet = scene.preset.startsWith("tablet")
            val window = scene.preset in listOf("desktop", "laptop")
            val pad = if (phone) 8 else if (tablet) 12 else if (scene.preset == "modal") 0 else 1
            val width = scene.frame.width + 2 * pad
            val height = scene.frame.height + 2 * pad + if (window) 30 else 0
            val scale = if (zoom > 0) zoom else (floor(100 * minOf(1f, (maxWidth.value - 48) / width,
                (maxHeight.value - 54) / height)) / 100).coerceAtLeast(.1f)
            val label = scene.frame.label + " · " + scene.frame.width + "×" + scene.frame.height + " · " + (scale * 100).roundToInt() + "%"
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())
                .widthIn(min = maxWidth).padding(horizontal = 24.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size((width * scale).dp, (height * scale).dp), contentAlignment = Alignment.Center) {
                    val radius = if (phone) 38 else if (tablet) 22 else 10
                    Column(Modifier.requiredSize(width.dp, height.dp).graphicsLayer(scaleX = scale, scaleY = scale).shadow(16.dp, RoundedCornerShape(radius.dp))
                        .clip(RoundedCornerShape(radius.dp)).background(if (phone || tablet) Color(0xff222220) else colors.line).padding(pad.dp)) {
                        if (window) Row(Modifier.fillMaxWidth().height(30.dp).background(if (dark) Color(0xff2c2b29) else colors.surface).padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf(Color(0xffec6358), Color(0xffefbd4f), Color(0xff65bd60)).forEach {
                                Box(Modifier.size(9.dp).background(it, CircleShape))
                            }
                            Text(document.space + " · " + screen.design.str("code") + " " + screen.design.str("name"),
                                Modifier.padding(start = 12.dp).widthIn(max = 520.dp).fillMaxWidth().background(colors.paper, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp), maxLines = 1, fontSize = 12.sp, lineHeight = 17.sp, color = colors.muted)
                        }
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape((radius - pad).dp)).background(Color.White)
                            .flowSelection(session, scene)
                            .clickable { select(null) }) {
                            val root = scene.root
                            if (root == null || root.children.isEmpty() && root.node.kind == "box" && "library" !in root.node) {
                                Text(if (editing) "요소가 없습니다. “요소 추가”에서 넣고 끌어서 놓으세요." else "아직 요소가 없습니다.",
                                    Modifier.align(Alignment.Center).padding(24.dp), color = Color.Gray)
                            }
                            if (root != null) {
                                val marks = activeAnnotations
                                val renderer = FlowRenderer(session, marks, numbers, preview.ifEmpty { blocks.first().design.obj("theme").str("systemId") })
                                renderer.Layer(root, Modifier.fillMaxSize(), root = true)
                            }
                        }
                    }
                }
                Text(label, Modifier.padding(10.dp), fontSize = 12.sp, color = colors.muted)
            }
        }
    }
}

@Composable
internal fun FlowHit(
    session: FlowSession,
    layer: FlowLayer,
    modifier: Modifier,
    marker: Int?,
    numbers: Boolean,
    content: @Composable () -> Unit,
) = with(session) {
    val target = layer.target
    val position = layer.node.obj("position")
    val movable = editing && position.str("mode") == "absolute" && layer.node.str("locked") != "true" &&
        listOf("x", "y").all { "start" in position.obj(it) && "end" !in position.obj(it) }
    var offset by remember(target) { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current.density
    val highlight = Color(0xff2a5bd7)
    val chosen = focus.target == target || target in focus.multiple
    val linked = highlighted == target
    val grouped = target in focus.multiple
    val shiftOffset = if (grouped) dragOffset else offset
    fun snap(value: Float) = if (alt) value.roundToInt() else (value / 4).roundToInt() * 4
    val drag = if (!movable) Modifier else Modifier.pointerInput(target, position) {
        detectDragGestures(
            onDragStart = {
                if (target !in focus.multiple && target != focus.target) select(target)
            },
            onDragCancel = { offset = Offset.Zero; dragOffset = Offset.Zero },
            onDragEnd = {
                val x = position.obj("x").num("start") + offset.x / density
                val y = position.obj("y").num("start") + offset.y / density
                if (target in focus.multiple) {
                    val chosenLayers = scene().root?.flatten().orEmpty().filter { it.target in focus.multiple }
                    val moved = chosenLayers.fold(blocks) { next, item ->
                        val box = item.freeRect() ?: return@fold next
                        scope.place(next, item, box.copy(x = snap(box.x + offset.x / density), y = snap(box.y + offset.y / density)))
                    }
                    change(moved)
                } else if (layer.freeRect() != null) {
                    val scene = scene()
                    val others = scene.root?.children.orEmpty().filter { it.target != target }.mapNotNull { it.freeRect() }
                    val moved = layer.freeRect()!!.snapped(offset.x / density, offset.y / density, others, scene.frame, alt)
                    change(scope.place(blocks, layer, moved))
                } else {
                    val moved = scope.editNode(blocks, target, "position.x.start", JsonPrimitive(snap(x)))
                    change(scope.editNode(moved, target, "position.y.start", JsonPrimitive(snap(y))))
                }
                offset = Offset.Zero
                dragOffset = Offset.Zero
            },
        ) { event, delta ->
            event.consume()
            offset += delta
            if (target in focus.multiple) dragOffset = offset
        }
    }
    val hover = remember(target) { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val click = if (editing || marker != null) Modifier.hoverable(hover).clickable {
        if (editing || !follow(annotations[target]?.design?.rows("actions")?.firstOrNull())) select(target)
    } else Modifier
    Box(modifier.testTag("flow-node-" + target.str("node")).offset { IntOffset(shiftOffset.x.roundToInt(), shiftOffset.y.roundToInt()) }.then(drag).then(click)
        .then(if (chosen) Modifier.border(2.dp, highlight) else if (hovered || linked) Modifier.border(1.dp, highlight) else Modifier), propagateMinConstraints = true) {
        content()
        if (editing && chosen && focus.multiple.isEmpty() && layer.freeRect() != null) Box(Modifier.matchParentSize()) {
            ResizeHandles(session, layer)
        } else if (marker != null && (numbers || hovered || linked || chosen)) Box(Modifier.matchParentSize()) {
            Text(if (numbers) marker.toString() else "ⓘ", Modifier.align(Alignment.TopEnd).testTag("flow-marker-" + target.str("node")).background(highlight, CircleShape)
                .clickable { select(target) }.padding(horizontal = 5.dp), color = Color.White, fontSize = 12.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun BoxScope.ResizeHandles(session: FlowSession, layer: FlowLayer) {
    val frame = layer.freeRect() ?: return
    val density = LocalDensity.current.density
    val alignments = listOf(
        Alignment.TopStart, Alignment.TopCenter, Alignment.TopEnd,
        Alignment.CenterStart, Alignment.Center, Alignment.CenterEnd,
        Alignment.BottomStart, Alignment.BottomCenter, Alignment.BottomEnd,
    )
    alignments.forEachIndexed { i, alignment ->
        if (i != 4) {
            var delta by remember(layer.target) { mutableStateOf(Offset.Zero) }
            Box(Modifier.align(alignment).offset { IntOffset(delta.x.roundToInt(), delta.y.roundToInt()) }
                .size(9.dp).background(Color.White).border(1.dp, Color(0xff2a5bd7))
                .pointerInput(frame, i) {
                    detectDragGestures(
                        onDragCancel = { delta = Offset.Zero },
                        onDragEnd = {
                            val step = if (session.alt) 1 else 4
                            val dx = (delta.x / density / step).roundToInt() * step
                            val dy = (delta.y / density / step).roundToInt() * step
                            val rect = frame.resized(dx, dy, i % 3 - 1, i / 3 - 1)
                            session.change(session.scope.place(session.blocks, layer, rect))
                            delta = Offset.Zero
                        },
                    ) { change, amount -> change.consume(); delta += amount }
                })
        }
    }
}

@Composable
private fun FlowToolbar(session: FlowSession, note: Boolean, zoom: Float, setZoom: (Float) -> Unit,
    numbers: Boolean, toggleNumbers: () -> Unit) = with(session) {
    val colors = LocalWebColors.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        Row(Modifier.horizontalScroll(rememberScrollState()).widthIn(min = width).height(32.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("← 뒤로", Modifier.height(28.dp).border(1.dp, if (canBack) colors.edge else colors.line, RoundedCornerShape(6.dp))
                .clickable(enabled = canBack) { travel(true) }.padding(horizontal = 10.dp, vertical = 4.dp),
                fontSize = 12.sp, lineHeight = 18.sp, color = if (canBack) colors.ink else colors.muted.copy(alpha = .6f))
            if (canForward) FlowButton("→") { travel(false) }
            Text(screen.design.str("code"), color = colors.muted, fontSize = 12.sp)
            if (editing) {
                FlowButton("↶ 실행 취소", enabled = canUndo) { history(true) }
                FlowButton("↷ 다시 실행", enabled = canRedo) { history(false) }
            }
            Text(if (editing) "문서 전체 테마" else "테마 미리보기", fontSize = 12.sp, color = colors.ink)
            val choices = mapOf("homelab" to "Homelab", "minimal" to "Minimal")
            val theme = blocks.first().design.obj("theme").str("systemId")
            val options = if (editing) choices else mapOf("" to "원본 (현재 문서)") + choices
            var open by remember { mutableStateOf(false) }
            Box {
                val dark = colors.paper.luminance() < .5f
                val border = if (dark) Color(0xffa9c6ff) else Color(0xff1f3f8f)
                Text((options[if (editing) theme else preview] ?: "선택") + "  ▾",
                    Modifier.clip(RoundedCornerShape(5.dp)).background(if (dark) Color(0xff202e46) else Color(0xffeef3fe))
                        .border(1.dp, border, RoundedCornerShape(5.dp)).clickable(enabled = !busy && !conflict) { open = true }
                        .padding(horizontal = 9.dp, vertical = 6.dp), color = border, fontSize = 12.sp, lineHeight = 20.sp)
                DropdownMenu(open, onDismissRequest = { open = false }) {
                    options.forEach { (name, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            open = false
                            if (editing) change(blocks.modifyModel(blocks.first().design.flowId) { it.field("theme", flowTheme(name)) })
                            else setMode(false, name)
                        })
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (!editing && width >= 790.dp) Text("요소를 누르면 이동 · (i)로 설명", fontSize = 12.sp, color = colors.muted)
            if (!editing && !note) Text("번호 모두 표시", Modifier.height(28.dp).clip(RoundedCornerShape(5.dp))
                .background(if (numbers) colors.wash else colors.paper).border(1.dp, colors.edge, RoundedCornerShape(5.dp))
                .clickable(onClick = toggleNumbers).padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 12.sp, lineHeight = 18.sp)
            if (!note) FlowSegment {
                listOf(0f, .5f, .75f, 1f).forEach { level ->
                    FlowTab(if (level == 0f) "맞춤" else (level * 100).toInt().toString() + "%", zoom == level, compact = true) { setZoom(level) }
                }
            }
            if (!panel) FlowButton("설명·댓글") { panel = true }
        }
    }
}

@Composable
private fun Modifier.flowSelection(session: FlowSession, scene: FlowScene): Modifier {
    if (!session.editing) return this
    val requester = remember { FocusRequester() }
    val density = LocalDensity.current.density
    var area by remember(scene) { mutableStateOf<Rect?>(null) }
    val layers = remember(scene) { scene.root?.children.orEmpty().filter { it.freeRect() != null } }
    return focusRequester(requester).onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when {
            (event.isMetaPressed || event.isCtrlPressed) && event.key == Key.A -> {
                session.selectMany(layers.map { it.target }.toSet())
                true
            }
            event.key == Key.Escape -> {
                session.select(null)
                true
            }
            else -> false
        }
    }.focusable().pointerInput(scene) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Press) {
                    requester.requestFocus()
                    session.shift = event.keyboardModifiers.isShiftPressed
                }
                session.alt = event.keyboardModifiers.isAltPressed
            }
        }
    }.pointerInput(scene, density) {
        var start = Offset.Zero
        var cursor = Offset.Zero
        detectDragGestures(
            onDragStart = { point ->
                start = point
                cursor = point
            },
            onDragCancel = { area = null },
            onDragEnd = {
                val selection = area
                if (selection != null) {
                    val targets = layers.filter { item ->
                        val box = item.freeRect() ?: return@filter false
                        selection.overlaps(Rect(box.x * density, box.y * density,
                            (box.x + box.width) * density, (box.y + box.height) * density))
                    }.map { it.target }.toSet()
                    val existing = if (session.shift) session.focus.multiple + listOfNotNull(session.focus.target) else emptySet()
                    session.selectMany(existing + targets)
                }
                area = null
            },
        ) { event, delta ->
            event.consume()
            cursor += delta
            area = Rect(min(start.x, cursor.x), min(start.y, cursor.y), max(start.x, cursor.x), max(start.y, cursor.y))
        }
    }.drawWithContent {
        drawContent()
        area?.let {
            drawRect(Color(0x302a5bd7), it.topLeft, it.size)
            drawRect(Color(0xff2a5bd7), it.topLeft, it.size, style = Stroke(1.dp.toPx()))
        }
    }
}

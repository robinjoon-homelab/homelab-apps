package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import xyz.robinjoon.agentdocs.client.editor.*
import kotlin.math.*

internal class MediaCanvasState(initial: MediaDrawingScene) {
    private val history = MediaHistory(initial)
    var scene by mutableStateOf(initial)
        private set
    var selected by mutableStateOf<String?>(null)
    var tool by mutableStateOf("select")
    var pen by mutableStateOf(MediaPen())
    var view by mutableStateOf(MediaViewport())
    var size by mutableStateOf(IntSize.Zero)
    var labelPoint by mutableStateOf<InkPoint?>(null)
    var rename by mutableStateOf(false)
    val item get() = scene.figure(selected)
    private val initialScene = initial
    val dirty get() = scene !== initialScene
    val canUndo get() = history.canUndo
    val canRedo get() = history.canRedo

    fun commit(next: MediaDrawingScene) {
        history.commit(next)
        scene = history.current
    }
    fun undo() { history.undo(); scene = history.current; selected = null }
    fun redo() { history.redo(); scene = history.current; selected = null }

    fun fit() {
        if (size.width == 0 || size.height == 0) return
        val frame = scene.frame
        val scale = min(size.width/frame.width, size.height/frame.height).coerceIn(0.001f, 3f)
        view = MediaViewport(scale, size.width/2f-frame.center.x*scale, size.height/2f-frame.center.y*scale)
    }

    fun zoom(factor: Float) {
        view = view.zoom(factor, InkPoint(size.width/2f,size.height/2f))
    }

    fun select(figure: MediaFigure?) {
        selected = figure?.id
        if (figure == null) return
        val data = figure.raw
        pen = runCatching {
            MediaPen(
                data.field("strokeColor").ifEmpty { "#1e1e1e" },
                data.field("backgroundColor").ifEmpty { "transparent" },
                data.field("strokeWidth").toFloatOrNull()?.roundToInt()?.coerceIn(1,32) ?: 2,
                data.field("fontSize").toFloatOrNull()?.roundToInt()?.coerceIn(8,200) ?: 20,
            )
        }.getOrDefault(MediaPen())
    }

    fun style(value: MediaPen) {
        pen = value
        selected?.let { commit(scene.style(it, value)) }
    }

    fun add(points: List<InkPoint>, text: String = "") {
        commit(scene.add(tool, points, pen, text))
        selected = scene.figures.last().id
        if (tool != "freedraw") tool = "select"
    }

    fun finishDrag(points: List<InkPoint>, resize: Boolean) {
        val a = points.first()
        val b = points.last()
        val dx = b.x-a.x
        val dy = b.y-a.y
        when (tool) {
            "pan" -> Unit
            "text" -> labelPoint = a
            "select" -> item?.let {
                if (resize) commit(scene.resize(it.id, it.box.width+dx, it.box.height+dy))
                else commit(scene.move(it.id, dx, dy))
            }
            "freedraw" -> add(points)
            else -> add(listOf(a,b))
        }
    }

    fun tap(p: InkPoint) {
        when (tool) {
            "select" -> select(scene.hit(p, 6f/view.scale))
            "text" -> labelPoint = p
            "pan", "freedraw" -> Unit
            else -> add(listOf(p, InkPoint(p.x+120,p.y+70)))
        }
    }
}

private val tools = mapOf(
    "select" to "선택", "pan" to "이동", "rectangle" to "직사각형", "ellipse" to "타원",
    "line" to "선", "arrow" to "화살표", "freedraw" to "펜", "text" to "텍스트",
)

@Composable
internal fun MediaCanvas(state: MediaCanvasState, enabled: Boolean) {
    val item = state.item
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        for ((key, label) in tools) {
            val modifier = if (state.tool == key) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier
            TextButton({ state.tool = key; state.selected = null }, modifier, enabled) { Text(label) }
        }
        TextButton({ state.zoom(0.8f) }) { Text("−") }
        TextButton(state::fit) { Text("${(state.view.scale * 100).roundToInt()}% 맞춤") }
        TextButton({ state.zoom(1.25f) }) { Text("+") }
        TextButton({ item?.let { state.commit(state.scene.delete(it.id)); state.selected = null } }, enabled = enabled && item != null) {
            Text("삭제")
        }
        if (item?.kind == "text") TextButton({ state.rename = true }, enabled = enabled) { Text("글 수정") }
    }
    MediaPalette(state, enabled)
    if (state.scene.figures.any { !it.editable }) {
        Text("잠긴 요소와 미지원 요소는 원본에 보존합니다. 일부 요소는 윤곽만 표시합니다.", fontSize = 12.sp)
    }
    val at = state.labelPoint
    if (at != null || state.rename) {
        var value by remember { mutableStateOf(if (state.rename) item?.text.orEmpty() else "") }
        fun dismiss() { state.labelPoint = null; state.rename = false }
        AlertDialog(
            onDismissRequest = ::dismiss,
            text = { OutlinedTextField(value, { value = it }, label = { Text("텍스트") }) },
            confirmButton = {
                TextButton({
                    if (at != null) state.add(listOf(at), value)
                    else if (item != null) state.commit(state.scene.rename(item.id, value))
                    dismiss()
                }, enabled = enabled && value.isNotBlank()) { Text("적용") }
            },
            dismissButton = { TextButton(::dismiss) { Text("취소") } },
        )
    }
    MediaSurface(state, enabled)
}

@Composable
private fun MediaPalette(state: MediaCanvasState, enabled: Boolean) {
    val pen = state.pen
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("선", fontSize = 13.sp)
        for (color in listOf("#1e1e1e", "#e03131", "#1971c2", "#2f9e44", "#f08c00")) {
            Swatch(color, pen.color == color, enabled) { state.style(pen.copy(color = color)) }
        }
        Text("채우기", fontSize = 13.sp)
        TextButton({ state.style(pen.copy(fill = "transparent")) }, enabled = enabled) { Text("없음") }
        for (color in listOf("#ffc9c9", "#a5d8ff", "#b2f2bb", "#ffec99")) {
            Swatch(color, pen.fill == color, enabled) { state.style(pen.copy(fill = color)) }
        }
        for (width in listOf(1, 2, 4)) {
            TextButton({ state.style(pen.copy(thickness = width)) }, enabled = enabled) {
                Text(if (width == pen.thickness) "✓ ${width}px" else "${width}px")
            }
        }
        if (state.tool == "text" || state.item?.kind == "text") {
            for (font in listOf(16,20,28,36)) {
                TextButton({ state.style(pen.copy(font = font)) }, enabled = enabled) { Text("글 $font") }
            }
        }
    }
}

@Composable
private fun Swatch(hex: String, active: Boolean, enabled: Boolean, choose: () -> Unit) {
    val color = Color(0xff000000.toInt() or hex.drop(1).toInt(16))
    Box(Modifier.size(25.dp).clickable(enabled, onClickLabel = hex, onClick = choose)
        .padding(if (active) 0.dp else 3.dp).background(color, CircleShape).border(1.dp, Color.Gray, CircleShape))
}

private fun Offset.ink() = InkPoint(x, y)
private fun MediaViewport.xy(point: InkPoint) = screen(point).let { Offset(it.x, it.y) }

@Composable
private fun MediaSurface(state: MediaCanvasState, enabled: Boolean) {
    val scene = state.scene
    var bitmap by remember(scene) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(scene) { mutableStateOf(false) }
    val drag = remember { mutableStateListOf<InkPoint>() }
    var resize by remember { mutableStateOf(false) }
    LaunchedEffect(scene) {
        try {
            bitmap = withContext(Dispatchers.Default) { decodeMedia(scene.picture().encodeToByteArray()) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        }
    }
    if (error) Text("그림을 표시하지 못했습니다. 장면 파일을 내려받을 수 있습니다.", color = MaterialTheme.colorScheme.error)
    val bounds = state.item?.bounds
    Canvas(
        Modifier.fillMaxSize().background(Color.White).clipToBounds().onSizeChanged {
            val initial = state.size == IntSize.Zero
            state.size = it
            if (initial) state.fit()
        }.semantics { contentDescription = "손그림 캔버스" }
            .pointerInput(enabled, state.tool, scene) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val p = state.view.scene(down.position.ink())
                    val end = state.item?.bounds?.end
                    resize = state.tool == "select" && end != null &&
                        hypot(end.x-p.x,end.y-p.y)*state.view.scale <= 14.dp.toPx()
                    drag.clear()
                    down.consume()
                    val completed = drag(down.id) { change ->
                        if (drag.isEmpty()) {
                            if (state.tool == "select" && !resize) state.select(scene.hit(p,8.dp.toPx()/state.view.scale))
                            drag.add(p)
                        }
                        val view = state.view
                        if (state.tool == "pan") {
                            val delta = change.positionChange()
                            state.view = view.copy(dx = view.dx+delta.x, dy = view.dy+delta.y)
                        } else drag.add(view.scene(change.position.ink()))
                        change.consume()
                    }
                    if (completed && drag.isEmpty()) state.tap(p)
                    else if (completed && drag.size > 1) state.finishDrag(drag.toList(), resize)
                    drag.clear()
                }
            },
    ) {
        val view = state.view
        val frame = scene.frame
        val start = view.screen(InkPoint(frame.x,frame.y))
        bitmap?.let {
            drawImage(it, dstOffset = IntOffset(start.x.roundToInt(), start.y.roundToInt()),
                dstSize = IntSize(max(1,(frame.width*view.scale).roundToInt()), max(1,(frame.height*view.scale).roundToInt())))
        }
        val blue = Color(0xff1971c2)
        if (bounds != null) {
            var top = view.xy(InkPoint(bounds.x, bounds.y))
            var bottom = view.xy(bounds.end)
            if (drag.size > 1 && state.tool == "select") {
                val delta = view.xy(drag.last())-view.xy(drag.first())
                if (!resize) top += delta
                bottom += delta
            }
            drawRect(blue, top, Size(max(1f,bottom.x-top.x), max(1f,bottom.y-top.y)), style = Stroke(1.dp.toPx()))
            drawCircle(blue, 5.dp.toPx(), bottom)
        }
        if (drag.size > 1 && state.tool !in setOf("pan","select","text")) {
            val a = view.xy(drag.first())
            val b = view.xy(drag.last())
            val top = Offset(min(a.x,b.x),min(a.y,b.y))
            val extent = Size(abs(b.x-a.x), abs(b.y-a.y))
            val pen = state.pen
            val color = Color(0xff000000.toInt() or pen.color.drop(1).toInt(16))
            val width = pen.thickness*view.scale
            when (state.tool) {
                "rectangle" -> drawRect(color, top, extent, style = Stroke(width))
                "ellipse" -> drawOval(color, top, extent, style = Stroke(width))
                "freedraw" -> for (i in 1 until drag.size) drawLine(color, view.xy(drag[i-1]), view.xy(drag[i]), width)
                else -> drawLine(color,a,b,width)
            }
        }
    }
}

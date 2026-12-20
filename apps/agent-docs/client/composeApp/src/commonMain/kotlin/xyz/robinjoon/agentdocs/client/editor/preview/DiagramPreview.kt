package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlin.math.exp
import kotlin.math.roundToInt

@Composable
fun DiagramPreview(source: String, language: String, modifier: Modifier = Modifier) {
    val math = language.trim().lowercase() in setOf("math", "latex", "katex")
    val colors = MaterialTheme.colorScheme
    val ink = if (colors.surface.luminance() < .45f) {
        Ink(Color(0xffcccccc), Color(0xff999999), Color(0xff1f2222), Color(0xff444444), colors.surface)
    } else {
        Ink(Color(0xff333333), Color(0xff666666), Color(0xffeeeeee), Color(0xffeeeeee), colors.surface)
    }
    val measurer = rememberTextMeasurer()
    var result by remember(math, ink, measurer) { mutableStateOf<Result<Drawing>?>(null) }
    LaunchedEffect(source, math, ink, measurer) {
        if (source.isBlank()) {
            result = null
            return@LaunchedEffect
        }
        if (!math) delay(250)
        result = try {
            val drawing = Drawing(ink) { text, size, italic ->
                measurer.measure(
                    text, TextStyle(
                        fontFamily = if (math) FontFamily.Serif else FontFamily.SansSerif,
                        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                        fontSize = size.sp, textAlign = TextAlign.Center,
                        lineHeight = (size * 1.35f).sp,
                    ), density = Density(1f), softWrap = false,
                )
            }
            drawing.diagram(source, math)
            Result.success(drawing)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val drawing = result?.getOrNull()
    val failure = result?.exceptionOrNull()
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        when {
            source.isBlank() -> Hint(if (math) "수식을 입력하세요." else "다이어그램 코드를 입력하세요.")
            failure != null -> PreviewFailure(source, math, failure as? Syntax)
            drawing == null -> Hint("다이어그램을 그리는 중…")
            else -> PreviewCanvas(drawing, math, source)
        }
    }
}

@Composable
private fun Hint(message: String) {
    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
}

@Composable
private fun PreviewFailure(source: String, math: Boolean, failure: Syntax?) {
    val color = MaterialTheme.colorScheme.error
    Column(
        Modifier.fillMaxWidth().border(1.dp, color, RoundedCornerShape(6.dp)).padding(12.dp, 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val title = if (math) "수식 오류" else "다이어그램 오류"
        Text(title + (failure?.let { " · ${it.line}번째 줄" } ?: ""), color = color, fontWeight = FontWeight.Bold)
        val line = failure?.let { source.lines().getOrNull(it.line - 1) }
        Text((if (math) source else line.orEmpty()).take(2048), color = color, fontFamily = FontFamily.Monospace)
        Hint(failure?.message ?: "미리보기를 만들 수 없습니다.")
    }
}

@Composable
private fun PreviewCanvas(drawing: Drawing, math: Boolean, source: String) {
    var open by remember { mutableStateOf(false) }
    val action = if (math) Modifier.horizontalScroll(rememberScrollState()).semantics { contentDescription = source }
    else Modifier.clickable(role = Role.Button) { open = true }.semantics { contentDescription = "다이어그램 크게 보기" }
    BoxWithConstraints(Modifier.fillMaxWidth().then(action), contentAlignment = Alignment.Center) {
        val factor = if (math) 1f else minOf(1f, maxWidth.value / drawing.width, maxHeight.value / drawing.height)
        Canvas(Modifier.size((drawing.width * factor).dp, (drawing.height * factor).dp)) {
            val scale = factor * density
            withTransform({ scale(scale, scale, Offset.Zero) }) { drawing.paint(this) }
        }
    }
    if (open) Viewer(drawing) { open = false }
}

internal data class Viewport(val zoom: Float, val origin: Offset) {
    fun at(point: Offset, factor: Float): Viewport {
        val next = (zoom * factor).coerceIn(.1f, 8f)
        return Viewport(next, point - (point - origin) * (next / zoom))
    }
}

@Composable
private fun Viewer(drawing: Drawing, close: () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(16.dp), shape = RoundedCornerShape(10.dp)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val density = LocalDensity.current.density
                val center = Offset(maxWidth.value / 2, (maxHeight.value - 45) / 2)
                val fit = minOf((center.x - 24) * 2 / drawing.width, (center.y - 24) * 2 / drawing.height).coerceIn(.1f, 8f)
                val initial = Viewport(fit, center - Offset(drawing.width, drawing.height) * (fit / 2))
                var view by remember(initial) { mutableStateOf(initial) }
                fun zoom(factor: Float) { view = view.at(center, factor) }
                val focus = remember { FocusRequester() }
                LaunchedEffect(focus) { focus.requestFocus() }
                Column(Modifier.fillMaxSize().onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (it.key) {
                        Key.Plus, Key.Equals, Key.NumPadAdd -> zoom(1.25f)
                        Key.Minus, Key.NumPadSubtract -> zoom(.8f)
                        Key.Zero, Key.NumPad0 -> view = initial
                        Key.Escape -> close()
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }.focusRequester(focus).focusable()) {
                    Row(
                        Modifier.fillMaxWidth().height(44.dp).padding(start = 14.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (center.x > 265f) Hint("휠로 확대·축소, 끌어서 이동")
                        Spacer(Modifier.weight(1f))
                        Control("−", "축소") { zoom(.8f) }
                        Control("${(view.zoom * 100).roundToInt()}%", "원래 크기로 보기", 56) { zoom(1 / view.zoom) }
                        Control("+", "확대") { zoom(1.25f) }
                        Control("화면에 맞춤", "화면에 맞춤", 86) { view = initial }
                        Control("×", "닫기", click = close)
                    }
                    HorizontalDivider()
                    Canvas(
                        Modifier.fillMaxSize().clipToBounds()
                            .pointerInput(initial, density) {
                                detectTransformGestures { point, pan, scale, _ ->
                                    val moved = view.at(point / density, scale)
                                    view = moved.copy(origin = moved.origin + pan / density)
                                }
                            }.pointerInput(initial, density) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.type == PointerEventType.Scroll) {
                                            val change = event.changes.first()
                                            view = view.at(change.position / density, exp(-change.scrollDelta.y * .1f))
                                            change.consume()
                                        }
                                    }
                                }
                            },
                    ) {
                        withTransform({
                            translate(view.origin.x * density, view.origin.y * density)
                            scale(view.zoom * density, view.zoom * density, Offset.Zero)
                        }) { drawing.paint(this) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Control(label: String, description: String, width: Int = 30, click: () -> Unit) {
    Box(
        Modifier.size(width.dp, 30.dp).clickable(role = Role.Button, onClick = click)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = if (width == 30) 20.sp else 13.sp, maxLines = 1)
    }
}

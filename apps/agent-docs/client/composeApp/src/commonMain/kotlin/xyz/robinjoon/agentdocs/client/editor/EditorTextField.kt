package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * Draws marks on the field's own text: weight, slant, strike, the code font and the link color. The
 * mapping is the identity, so offsets, selection and IME composition are exactly those of the plain text;
 * backgrounds and link underlines are painted separately by [drawDecorations].
 */
internal class MarkTransformation(
    private val rich: RichText,
    private val styles: EditorStyles,
    private val fontSize: TextUnit,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.text != rich.text) return TransformedText(text, OffsetMapping.Identity)
        val builder = AnnotatedString.Builder(text)
        for (run in rich.runs()) {
            val style = markStyle(run.bits, run.href, styles, fontSize) ?: continue
            builder.addStyle(style, run.start, run.end)
        }
        return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }

    override fun equals(other: Any?): Boolean =
        other is MarkTransformation && other.rich == rich && other.styles == styles && other.fontSize == fontSize

    override fun hashCode(): Int = rich.hashCode()
}

internal fun markStyle(bits: Int, href: String?, styles: EditorStyles, fontSize: TextUnit): SpanStyle? {
    if (bits == 0 && href == null) return null
    val code = bits and Marks.CODE != 0
    return SpanStyle(
        fontWeight = if (bits and Marks.BOLD != 0) FontWeight.W700 else null,
        fontStyle = if (bits and Marks.ITALIC != 0) FontStyle.Italic else null,
        fontFamily = if (code) FontFamily.Monospace else null,
        fontSize = if (code && fontSize != TextUnit.Unspecified) styles.inlineCodeSize(fontSize) else TextUnit.Unspecified,
        color = if (href != null) styles.action else Color.Unspecified,
        textDecoration = if (bits and Marks.STRIKE != 0) TextDecoration.LineThrough else null,
    )
}

/** Rectangles of [start, end) per visual line, from the laid-out text. */
internal fun TextLayoutResult.lineRects(start: Int, end: Int): List<Rect> {
    val length = layoutInput.text.length
    val from = start.coerceIn(0, length)
    val to = end.coerceIn(from, length)
    if (from == to) return emptyList()
    val rects = mutableListOf<Rect>()
    for (line in getLineForOffset(from)..getLineForOffset(to - 1)) {
        val lineStart = maxOf(from, getLineStart(line))
        val lineEnd = minOf(to, getLineEnd(line, visibleEnd = true))
        if (lineStart >= lineEnd) continue
        val left = getHorizontalPosition(lineStart, usePrimaryDirection = true)
        val right = if (lineEnd >= getLineEnd(line, visibleEnd = true)) getLineRight(line) else getHorizontalPosition(lineEnd, usePrimaryDirection = true)
        rects += Rect(minOf(left, right), getLineTop(line), maxOf(left, right), getLineBottom(line))
    }
    return rects
}

/**
 * Inline code chips (radius 4 on --bg-hover), comment highlights (--hl-mark with a 2px warning line) and
 * link underlines (the link color at 40%, dotted for document links), behind the text as on the web. The
 * web chip also pads its text by 5px on each side; here the chip is drawn 3dp wider instead, because
 * padding would need a non-identity offset mapping and that risks IME composition.
 */
private fun DrawScope.drawDecorations(
    layout: TextLayoutResult,
    rich: RichText,
    highlights: List<FieldHighlight>,
    activeThread: String?,
    styles: EditorStyles,
) {
    for (highlight in highlights) {
        if (highlight.whole) continue
        val color = if (highlight.threadId == activeThread) styles.markActive else styles.mark
        for (rect in layout.lineRects(highlight.start, highlight.end)) {
            drawRect(color, rect.topLeft, rect.size)
            drawRect(styles.warn, Offset(rect.left, rect.bottom - 2.dp.toPx()), Size(rect.width, 2.dp.toPx()))
        }
    }
    val length = layout.layoutInput.text.length
    if (rich.length != length || length == 0) return
    for (run in rich.runs()) {
        if (run.bits and Marks.CODE != 0) {
            for (rect in layout.lineRects(run.start, run.end)) {
                val glyph = layout.getBoundingBox(run.start.coerceAtMost(length - 1))
                val top = maxOf(rect.top, glyph.top - 1.dp.toPx())
                val bottom = minOf(rect.bottom, glyph.bottom + 1.dp.toPx())
                drawRoundRect(
                    styles.wash,
                    Offset(rect.left - 3.dp.toPx(), top),
                    Size(rect.width + 6.dp.toPx(), bottom - top),
                    CornerRadius(4.dp.toPx()),
                )
            }
        }
        val href = run.href ?: continue
        val dotted = href.startsWith("doc:")
        for (rect in layout.lineRects(run.start, run.end)) {
            val line = layout.getLineForVerticalPosition(rect.center.y)
            val y = layout.getLineBaseline(line) + 2.dp.toPx()
            drawLine(
                styles.action.copy(alpha = 0.4f),
                Offset(rect.left, y),
                Offset(rect.right, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = if (dotted) PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 2.dp.toPx())) else null,
            )
        }
    }
}

/**
 * One editable field bound to the engine. The field keeps its own [TextFieldValue] so IME composition
 * survives; whenever the engine's text or selection for this field differs, the engine wins. Read-only
 * fields stay selectable, so a reader can select text to comment on it.
 */
@Composable
internal fun EditorTextField(
    controller: EditorController,
    field: FieldRef,
    text: RichText,
    style: TextStyle,
    clipboard: EditorClipboard,
    modifier: Modifier = Modifier,
    plain: Boolean = false,
    placeholder: String? = null,
) {
    val styles = rememberEditorStyles()
    // Derived per field, so a keystroke elsewhere does not recompose this field.
    val caretState = remember(field) { derivedStateOf { (controller.state.selection as? Selection.Caret)?.takeIf { it.field == field } } }
    val caret = caretState.value
    val wantsFocus by remember(field) { derivedStateOf { controller.focusTarget == field } }
    var local by remember(field) { mutableStateOf(TextFieldValue(text.text, TextRange(text.length))) }
    val value = when {
        local.text != text.text -> TextFieldValue(
            text.text,
            caret?.let { TextRange(it.start, it.end) } ?: TextRange(local.selection.end.coerceAtMost(text.length)),
        )
        caret != null && (local.selection.start != caret.start || local.selection.end != caret.end) ->
            local.copy(selection = TextRange(caret.start.coerceAtMost(text.length), caret.end.coerceAtMost(text.length)))
        else -> local
    }
    val requester = remember { FocusRequester() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val host = controller.host
    val block = controller.state.block(field.blockId)
    val highlights = remember(host.threads, block, field) {
        block?.let { Anchors.highlights(host.threads, it, field) }.orEmpty()
    }
    val activeThread = host.activeThreadId
    val drawn = remember(plain, text) { if (plain) RichText.plain(text.text) else text }
    val transformation = remember(plain, text, styles, style.fontSize) {
        if (plain) VisualTransformation.None else MarkTransformation(text, styles, style.fontSize)
    }
    // A field replaced while focused (for example by a kind change into code) hands focus to its successor.
    DisposableEffect(field) {
        onDispose {
            controller.geometry.remove(field)
            controller.onFieldDisposed(field)
        }
    }
    LaunchedEffect(wantsFocus) {
        if (wantsFocus) {
            // A block created by this edit is laid out one frame later; retry once if it is not attached yet.
            if (!requester.tryRequestFocus()) {
                withFrameNanos { }
                requester.tryRequestFocus()
            }
            if (controller.focusTarget == field) controller.focusTarget = null
        }
    }
    Box(modifier) {
        BasicTextField(
            value = value,
            onValueChange = { next ->
                local = next
                controller.onFieldChange(field, next)
            },
            readOnly = controller.readOnly,
            textStyle = style,
            cursorBrush = SolidColor(styles.ink),
            visualTransformation = transformation,
            onTextLayout = {
                layout = it
                controller.geometry.setLayout(field, it)
            },
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { controller.geometry.setCoordinates(field, it) }
                .drawBehind { layout?.let { drawDecorations(it, drawn, highlights, activeThread, styles) } }
                .pointerInput(field, controller.readOnly, text, highlights) {
                    // Links follow on click while reading and on Cmd/Ctrl+click while editing (web DocumentEditor
                    // click handler); a click on highlighted text opens its thread. The field still places the caret.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val modified = currentEvent.keyboardModifiers.let { it.isMetaPressed || it.isCtrlPressed }
                        val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
                        if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                        val laid = layout ?: return@awaitEachGesture
                        if (text.length == 0) return@awaitEachGesture
                        val offset = laid.getOffsetForPosition(up.position).coerceAtMost(text.length - 1)
                        if (!laid.getBoundingBox(offset).inflate(2f).contains(up.position)) return@awaitEachGesture
                        highlights.firstOrNull { !it.whole && offset in it.start until it.end }?.let { host.onActivateThread(it.threadId) }
                        val href = if (plain) null else text.hrefAt(offset)
                        if (href != null && (controller.readOnly || modified)) controller.followLink(href, text.linkText(offset))
                    }
                }
                .focusRequester(requester)
                .onFocusChanged { focus ->
                    if (focus.isFocused) controller.onFieldFocused(field, value) else controller.onFieldBlurred(field)
                }
                .onPreviewKeyEvent { event -> controller.handleFieldKey(field, event, value, layout, clipboard) },
        )
        if (placeholder != null && text.length == 0) {
            Text(placeholder, style = style.copy(color = styles.muted))
        }
    }
}

/** The whole text of the link around [offset], used as the file name when saving an attachment. */
private fun RichText.linkText(offset: Int): String {
    val href = hrefAt(offset) ?: return ""
    var start = offset
    while (start > 0 && hrefAt(start - 1) == href) start--
    var end = offset + 1
    while (end < length && hrefAt(end) == href) end++
    return text.substring(start, end)
}

/** requestFocus throws IllegalStateException while the target node is not attached yet; report that instead. */
internal fun FocusRequester.tryRequestFocus(): Boolean =
    try {
        requestFocus()
        true
    } catch (notAttached: IllegalStateException) {
        false
    }

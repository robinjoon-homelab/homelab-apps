package xyz.robinjoon.agentdocs.client.ui.history

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.ClientDiff
import xyz.robinjoon.agentdocs.client.editor.flow.flowId
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

@Composable
internal fun HistoryCounts(diff: ClientDiff) {
    val web = LocalWebColors.current
    val counts = remember(diff) { diff.changes.groupingBy { it.change }.eachCount() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("+${counts["added"] ?: 0}", color = web.ok, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        Text("~${counts["modified"] ?: 0}", color = web.warn, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        Text("−${counts["removed"] ?: 0}", color = web.danger, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        counts["moved"]?.let { Text("↕$it", fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
    }
}

@Composable
internal fun HistoryMarkdown(text: String) {
    val web = LocalWebColors.current
    val annotated = remember(text, web) {
        buildAnnotatedString {
            for (line in text.lineSequence()) {
                val color = when {
                    line.startsWith("+++") || line.startsWith("---") || line.startsWith("@@") -> web.muted
                    line.startsWith("+") -> web.ok
                    line.startsWith("-") -> web.danger
                    else -> web.ink
                }
                withStyle(SpanStyle(color)) { appendLine(line) }
            }
        }
    }
    SelectionContainer {
        Text(annotated, Modifier.fillMaxWidth().background(web.surface, RoundedCornerShape(6.dp)).padding(14.dp, 12.dp),
            fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.15.sp)
    }
}

/** A block, the item in it, and the side of that item. */
internal typealias ValueKey = Triple<String, Int, String>

/**
 * What the reader opened in one comparison. A block scrolled out of sight is not kept, so this is remembered outside of
 * it. Only opened values are held; keeping one for every value would grow with the document.
 */
internal class OpenedBlocks {
    val items = mutableStateMapOf<String, Int>()
    val values = mutableStateMapOf<ValueKey, Int>()
}

/** The blocks of a comparison. Only those in sight are drawn: a comparison can hold over a thousand changed ones. */
internal fun LazyListScope.historyBlocks(rows: List<HistoryRow>, opened: OpenedBlocks, current: Boolean, restore: ((String) -> Unit)?) {
    itemsIndexed(rows, key = { _, row -> row.block.flowId }) { index, row ->
        HistoryBlock(row, opened, if (current) "지금" else "이후", restore, Modifier.padding(top = if (index == 0) 0.dp else 4.dp))
    }
}

@Composable
private fun HistoryBlock(row: HistoryRow, opened: OpenedBlocks, afterLabel: String, restore: ((String) -> Unit)?, modifier: Modifier) {
    val web = LocalWebColors.current
    val (marker, fg, bg) = when (row.change?.change) {
        "added" -> Triple("+", web.ok, web.okBg)
        "modified" -> Triple("~", web.warn, web.warnBg)
        "removed" -> Triple("−", web.danger, web.dangerBg)
        "moved" -> Triple("↕", web.ink, Color.Transparent)
        else -> Triple("", web.ink, Color.Transparent)
    }
    Row(modifier.fillMaxWidth().background(bg, RoundedCornerShape(6.dp)).padding(top = 4.dp, end = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(marker, Modifier.width(24.dp), color = fg, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Column(Modifier.weight(1f).alpha(if (marker == "−") .65f else 1f)) {
            if (restore != null && row.restorable) WebButton("이 블록만 복원", { restore(row.block.flowId) }, small = true)
            BlockHeading(row.text.title, marker == "−")
            if (row.text.fields.isNotEmpty()) Column(Modifier.padding(top = 6.dp).stripe(fg).padding(10.dp, 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (row.text.note.isNotEmpty()) Text(row.text.note, color = web.muted, fontSize = 13.sp, lineHeight = 20.sp)
                BlockFields(row.block.flowId, row.text.fields, afterLabel, opened)
            }
        }
    }
}

private fun Modifier.stripe(color: Color) = drawBehind { drawLine(color, Offset.Zero, Offset(0f, size.height), 4.dp.toPx()) }

@Composable
private fun BlockHeading(title: BlockTitle, removed: Boolean) {
    val web = LocalWebColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.kind, color = web.muted, fontSize = 12.sp, lineHeight = 24.sp)
        if (title.code.isNotBlank()) Text(title.code, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 24.sp)
        if (title.name.isNotBlank()) Text(title.name.take(300), Modifier.weight(1f, fill = false), fontSize = 15.sp, lineHeight = 24.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = if (removed) TextDecoration.LineThrough else null)
    }
}

/** Draws a limited number of items at a time, since a rewritten screen can change thousands of them. */
@Composable
private fun BlockFields(block: String, fields: List<BlockField>, afterLabel: String, opened: OpenedBlocks) {
    val web = LocalWebColors.current
    val shown = opened.items[block] ?: 30
    fields.take(shown).forEachIndexed { index, field ->
        if (field.layer.isNotEmpty() && field.layer != fields.getOrNull(index - 1)?.layer) {
            Text(field.layer.take(300), fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
        }
        val folded = remember(field) { listOf(foldedText(field.before.orEmpty(), field.after), foldedText(field.after, field.before)) }
        Column {
            Text(field.label.take(300), color = web.muted, fontSize = 12.sp, lineHeight = 19.sp)
            if (field.before != null) FieldValue("이전", field.before, folded[0], web.danger, opened, ValueKey(block, index, "이전"))
            FieldValue(if (field.before != null) afterLabel else null, field.after, folded[1], web.ok, opened, ValueKey(block, index, afterLabel))
        }
    }
    val rest = fields.size - shown
    if (rest > 0) FieldToggle("▼ 항목 ${rest}개 더 보기") { opened.items[block] = shown + 100 }
}

@Composable
private fun FieldValue(side: String?, text: String, folded: String, color: Color, opened: OpenedBlocks, key: ValueKey) {
    val pieces = opened.values[key] ?: 0
    val drawn = if (pieces == 0) folded else text.take(text.boundary(5_000 * pieces))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (side != null) Text(side, color = color, fontSize = 12.sp, lineHeight = 21.sp)
        Column(Modifier.weight(1f)) {
            Text(drawn, fontSize = 14.sp, lineHeight = 21.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (pieces == 0 && folded != text) FieldToggle("▶ 펼치기") { opened.values[key] = 1 }
                if (pieces > 0 && drawn.length < text.length) FieldToggle("▼ ${text.length - drawn.length}자 더 보기") { opened.values[key] = pieces + 1 }
                if (pieces > 0) FieldToggle("▲ 접기") { opened.values.remove(key) }
            }
        }
    }
}

@Composable
private fun FieldToggle(label: String, toggle: () -> Unit) =
    Text(label, Modifier.clickable(onClick = toggle), color = LocalWebColors.current.muted, fontSize = 12.sp, lineHeight = 19.sp)

private const val FOLDED_LENGTH = 200
private const val FOLDED_LINES = 5

/** How much of the shared text stays in front of the first difference. */
private const val LEAD = 60

/** Keeps the two halves of one character together. */
private fun String.boundary(index: Int) = if (getOrNull(index)?.isLowSurrogate() == true) index - 1 else index

private fun window(text: String, start: Int): String {
    val breaks = generateSequence(text.indexOf('\n', start)) { text.indexOf('\n', it + 1) }.takeWhile { it >= 0 }
    val end = minOf(breaks.elementAtOrNull(FOLDED_LINES - 1) ?: text.length, start + FOLDED_LENGTH)
    return text.substring(start, text.boundary(end))
}

/**
 * The part of a long text to show while it is folded, or the text itself when it is short. Next to the [other] side of
 * a comparison it is the part where the two begin to differ; otherwise two different texts could look the same.
 */
internal fun foldedText(text: String, other: String? = null): String {
    val head = window(text, 0)
    if (head == text) return text
    val difference = other?.commonPrefixWith(text)?.length ?: 0
    if (other == null || difference + LEAD <= head.length) return "$head…"
    // 다른 쪽보다 먼저 끝난 글은 그 줄에 보여 줄 것이 없으므로 마지막 글자들을 대신 보여 준다.
    val line = (text.lastIndexOf('\n', difference - 1) + 1).takeIf { it < text.length } ?: 0
    val start = text.boundary(maxOf(line, difference - LEAD))
    val part = window(text, start)
    return (if (start == 0) "" else "…") + part + if (start + part.length == text.length) "" else "…"
}

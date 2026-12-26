package xyz.robinjoon.agentdocs.client.ui.history

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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

@Composable
internal fun HistoryBlocks(comparison: HistoryComparison, changed: Boolean, initial: Boolean, current: Boolean, restore: ((String) -> Unit)?) {
    val web = LocalWebColors.current
    val rows = if (changed) comparison.rows.filter { it.change != null } else comparison.rows
    if (rows.isEmpty()) {
        Text(if (initial) "첫 리비전에 본문이 없습니다." else "두 버전의 본문이 같습니다.", color = web.muted)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEach { row ->
            key(row.block.flowId) {
                val change = row.change
                val (marker, fg, bg) = when (change?.change) {
                    "added" -> Triple("+", web.ok, web.okBg)
                    "modified" -> Triple("~", web.warn, web.warnBg)
                    "removed" -> Triple("−", web.danger, web.dangerBg)
                    "moved" -> Triple("↕", web.ink, Color.Transparent)
                    else -> Triple("", web.ink, Color.Transparent)
                }
                Row(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(6.dp)).padding(top = 4.dp, end = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(marker, Modifier.width(24.dp), color = fg, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Column(Modifier.weight(1f).alpha(if (marker == "−") .65f else 1f)) {
                        if (restore != null && row.restorable) WebButton("이 블록만 복원", { restore(row.block.flowId) }, small = true)
                        BlockHeading(row.text.title, marker == "−")
                        if (row.text.fields.isNotEmpty()) Column(Modifier.padding(top = 6.dp).stripe(fg).padding(10.dp, 6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) { BlockFields(row.text.fields, if (current) "지금" else "이후") }
                    }
                }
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
private fun BlockFields(fields: List<BlockField>, afterLabel: String) {
    val web = LocalWebColors.current
    var shown by remember(fields) { mutableIntStateOf(30) }
    fields.take(shown).forEachIndexed { index, field ->
        if (field.layer.isNotEmpty() && field.layer != fields.getOrNull(index - 1)?.layer) {
            Text(field.layer.take(300), fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column {
            Text(field.label.take(300), color = web.muted, fontSize = 12.sp, lineHeight = 19.sp)
            if (field.before != null) FieldValue("이전", field.before, web.danger)
            FieldValue(if (field.before != null) afterLabel else null, field.after, web.ok)
        }
    }
    val rest = fields.size - shown
    if (rest > 0) FieldToggle("▼ 항목 ${rest}개 더 보기") { shown += 100 }
}

@Composable
private fun FieldValue(side: String?, text: String, color: Color) {
    var shown by remember(text) { mutableIntStateOf(0) }
    val clipped = remember(text, shown) { clipValue(text, shown) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (side != null) Text(side, color = color, fontSize = 12.sp, lineHeight = 21.sp)
        Column(Modifier.weight(1f)) {
            Text(clipped, fontSize = 14.sp, lineHeight = 21.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (clipped.length < text.length) FieldToggle(if (shown == 0) "▶ 펼치기" else "▼ ${text.length - clipped.length}자 더 보기") { shown++ }
                if (shown > 0) FieldToggle("▲ 접기") { shown = 0 }
            }
        }
    }
}

@Composable
private fun FieldToggle(label: String, toggle: () -> Unit) =
    Text(label, Modifier.clickable(onClick = toggle), color = LocalWebColors.current.muted, fontSize = 12.sp, lineHeight = 19.sp)

/** The part of a value to draw after it was opened [times]: a few lines at first, then a bounded piece at a time. */
internal fun clipValue(text: String, times: Int): String {
    val part = if (times > 0) text.take(5_000 * times) else text.lineSequence().take(5).joinToString("\n").take(200)
    return if (part.length < text.length && part.lastOrNull()?.isHighSurrogate() == true) part.dropLast(1) else part
}

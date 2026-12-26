package xyz.robinjoon.agentdocs.client.ui.history

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import kotlinx.serialization.json.JsonObject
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
internal fun HistoryBlocks(comparison: HistoryComparison, changed: Boolean, initial: Boolean, restore: ((String) -> Unit)?) {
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
                        Block(row.block, marker == "−")
                        val previous = change?.before ?: row.previous
                        if (change?.change == "modified" && previous != null) {
                            var expanded by remember { mutableStateOf(false) }
                            Column(Modifier.padding(top = 6.dp).stripe(web.warn).padding(10.dp, 6.dp)) {
                                Text(if (expanded) "▼ 이전 내용" else "▶ 이전 내용", Modifier.clickable { expanded = !expanded },
                                    color = web.muted, fontSize = 12.sp, lineHeight = 19.sp)
                                if (expanded) Block(previous)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.stripe(color: Color) = drawBehind { drawLine(color, Offset.Zero, Offset(0f, size.height), 4.dp.toPx()) }

@Composable
private fun Block(source: JsonObject, removed: Boolean = false) {
    Text(blockText(source), fontSize = 15.sp, lineHeight = 24.sp, style = MaterialTheme.typography.bodyMedium.copy(
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        textDecoration = if (removed) TextDecoration.LineThrough else null))
}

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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.*
import xyz.robinjoon.agentdocs.client.editor.media.MediaBlock
import xyz.robinjoon.agentdocs.client.editor.media.rememberAssetDownload
import xyz.robinjoon.agentdocs.client.editor.preview.DiagramPreview
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.document.plainText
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
internal fun HistoryBlocks(
    state: AppState, comparison: HistoryComparison, changed: Boolean, initial: Boolean, restore: ((String) -> Unit)?,
) {
    val web = LocalWebColors.current
    val ordinals = remember(comparison) { listOrdinals(comparison.rows.map { DocBlock.decode(it.block) }) }
    val rows = if (changed) comparison.rows.filter { it.change != null } else comparison.rows
    if (rows.isEmpty()) {
        Text(if (initial) "첫 리비전에 본문이 없습니다." else "두 버전의 본문이 같습니다.", color = web.muted)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEach { row ->
            key(row.block.id) {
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
                        if (restore != null && row.restorable) WebButton("이 블록만 복원", { restore(row.block.id) }, small = true)
                        Block(state, row.block, ordinals[row.block.id], change?.changedCells.orEmpty(), marker == "−")
                        val previous = change?.before ?: row.previous
                        if (change?.change == "modified" && previous != null && row.block.type != "table") {
                            InlineChanges(previous, row.block)
                            var expanded by remember { mutableStateOf(false) }
                            Column(Modifier.padding(top = 6.dp).stripe(web.warn).padding(10.dp, 6.dp)) {
                                Text(if (expanded) "▼ 이전 내용" else "▶ 이전 내용", Modifier.clickable { expanded = !expanded },
                                    color = web.muted, fontSize = 12.sp, lineHeight = 19.sp)
                                if (expanded) Block(state, previous)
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
private fun InlineChanges(before: EditorBlock, after: EditorBlock) {
    val supported = BlockTypes.TEXT + "code"
    if (before.type !in supported || after.type !in supported) return
    val text = remember(before, after) {
        val left = visibleText(before)
        val right = visibleText(after)
        if (left == right) null else buildAnnotatedString {
            for ((part, added) in inlineChanges(left, right)) {
                when (added) {
                    true -> withStyle(SpanStyle(Color(0xff14532d), background = Color(0xffd5f5df), textDecoration = TextDecoration.Underline)) { append(part) }
                    false -> withStyle(SpanStyle(Color(0xff7f1d1d), background = Color(0xffffe0e0), textDecoration = TextDecoration.LineThrough)) { append(part) }
                    null -> append(part)
                }
            }
        }
    }
    if (text != null) Text(text, Modifier.stripe(LocalWebColors.current.line).padding(12.dp, 8.dp), fontSize = 15.sp, lineHeight = 24.sp)
}

@Composable
private fun Block(state: AppState, source: EditorBlock, ordinal: Int? = null, cells: List<ClientCellRef> = emptyList(), removed: Boolean = false) {
    val block = remember(source) { DocBlock.decode(source) }
    val web = LocalWebColors.current
    val style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        textDecoration = if (removed) TextDecoration.LineThrough else null)
    when (val body = block.body) {
        is Body.Text -> {
            val text = richText(state, body.rich)
            when (block.type) {
                "heading" -> {
                    val size = listOf(26, 21, 17, 16, 15, 15)[block.level - 1]
                    Text(text, style = style, fontSize = size.sp, lineHeight = (size * 1.3).sp, fontWeight = FontWeight.Bold)
                }
                "listItem" -> Row(Modifier.padding(start = (block.depth * 24).dp)) {
                    Text(when (block.style) {
                        "numbered" -> "${ordinal ?: 1}."
                        "task" -> if (block.checked) "☑" else "☐"
                        else -> "•"
                    }, Modifier.width(24.dp), style = style, color = web.muted)
                    Text(text, style = style, textDecoration = if (block.checked) TextDecoration.LineThrough else style.textDecoration)
                }
                "quote" -> Text(text, Modifier.stripe(web.edge).padding(start = 14.dp, top = 2.dp, bottom = 2.dp), style = style, color = web.muted)
                "callout" -> {
                    val color = when (block.kind) {
                        "tip" -> web.ok
                        "warning" -> web.warn
                        "caution" -> web.danger
                        "important" -> web.agent
                        else -> web.focus
                    }
                    Column(Modifier.fillMaxWidth().background(web.surface).stripe(color).padding(14.dp, 10.dp)) {
                        Text(block.kind.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(text, style = style)
                    }
                }
                else -> Text(text, style = style)
            }
        }
        is Body.Code -> if (block.language == "mermaid") DiagramPreview(body.code, block.language)
            else Column(Modifier.fillMaxWidth().background(web.surface).padding(14.dp, 12.dp)) {
                if (block.language.isNotEmpty()) MutedSmall(block.language)
                SelectionContainer {
                    Text(body.code, Modifier.horizontalScroll(rememberScrollState()), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                }
            }
        is Body.Table -> BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxOf(92.dp, maxWidth / body.columns.size.coerceAtLeast(1))
            val changed = remember(cells) { cells.toSet() }
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                body.rows.forEachIndexed { index, row ->
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        body.columns.forEachIndexed { col, column ->
                            val highlight = ClientCellRef(row.id, column.id) in changed
                            val fill = if (highlight) web.warnBg else if (index == 0) web.surface else Color.Transparent
                            Text(richText(state, row.cells[col].rich), Modifier.width(width).fillMaxHeight().background(fill)
                                .border(1.dp, if (highlight) web.warn else web.line).padding(10.dp, 6.dp), style = style,
                                fontSize = 14.sp, fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal,
                                textAlign = when (column.align) {
                                    "right" -> TextAlign.Right
                                    "center" -> TextAlign.Center
                                    else -> TextAlign.Left
                                })
                        }
                    }
                }
            }
        }
        Body.Opaque -> when (source.type) {
            "image", "drawing" -> MediaBlock(source)
            "divider" -> HorizontalDivider(color = web.line)
            else -> Text(plainText(source), style = style)
        }
    }
}

@Composable
private fun richText(state: AppState, rich: RichText): AnnotatedString {
    val web = LocalWebColors.current
    val handler = LocalUriHandler.current
    val download = rememberAssetDownload()
    return remember(rich, web, handler, download) {
        buildAnnotatedString {
            append(rich.text)
            for (run in rich.runs()) {
                val href = run.href
                val code = run.bits and Marks.CODE != 0
                val style = SpanStyle(
                    fontWeight = if (run.bits and Marks.BOLD != 0) FontWeight.Bold else null,
                    fontStyle = if (run.bits and Marks.ITALIC != 0) FontStyle.Italic else null,
                    fontFamily = if (code) FontFamily.Monospace else null,
                    fontSize = if (code) 0.9.em else 1.em,
                    background = if (code) web.wash else Color.Unspecified,
                    color = if (href != null) web.action else Color.Unspecified,
                    textDecoration = if (run.bits and Marks.STRIKE != 0) TextDecoration.LineThrough else null,
                )
                addStyle(style, run.start, run.end)
                if (href != null) addLink(LinkAnnotation.Clickable(href) {
                    when {
                        href.startsWith("asset:") -> download(href, rich.text.substring(run.start, run.end))
                        href.startsWith("/") -> state.openWebPath(href)
                        href.startsWith("doc:") -> state.navigate(xyz.robinjoon.agentdocs.client.ui.Route.Document(href.removePrefix("doc:")))
                        href.startsWith("https://") || href.startsWith("http://") || href.startsWith("mailto:") ->
                            runCatching { handler.openUri(href) }.onFailure { state.message("링크를 열 수 없습니다.") }
                    }
                }, run.start, run.end)
            }
        }
    }
}

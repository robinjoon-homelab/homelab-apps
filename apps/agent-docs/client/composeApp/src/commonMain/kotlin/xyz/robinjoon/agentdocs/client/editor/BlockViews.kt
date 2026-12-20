package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import xyz.robinjoon.agentdocs.client.editor.media.MediaBlock
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons

private val CALLOUT_LABELS = mapOf("note" to "NOTE", "tip" to "TIP", "important" to "IMPORTANT", "warning" to "WARNING", "caution" to "CAUTION")

/** The web editor's paragraph placeholder, shown on the empty paragraph that holds the caret. */
internal const val PARAGRAPH_PLACEHOLDER = "'/'로 블록 추가 · '[['로 문서 링크 · '@'로 멘션"

/** Vertical margins of a block box (editor.css); neighbours collapse to the larger one, as CSS margins do. */
internal fun blockMargins(block: DocBlock, styles: EditorStyles): Pair<Dp, Dp> = when (block.type) {
    BlockTypes.HEADING -> styles.headingMargin(block.level) to 0.dp
    BlockTypes.CALLOUT -> 6.dp to 6.dp
    BlockTypes.CODE, BlockTypes.TABLE -> 8.dp to 8.dp
    BlockTypes.IMAGE, BlockTypes.DRAWING -> 10.dp to 10.dp
    else -> 0.dp to 0.dp
}

/**
 * One block box: its content plus what the web draws on the box itself, the selected-node outline, the
 * comment highlight of a block anchor and the agent change bar. Reports its bounds for the handle and drag.
 */
@Composable
internal fun BlockRow(
    controller: EditorController,
    block: DocBlock,
    ordinal: Int?,
    selected: Boolean,
    clipboard: EditorClipboard,
    modifier: Modifier = Modifier,
) {
    val styles = rememberEditorStyles()
    val host = controller.host
    val threads = remember(host.threads, block.id) {
        host.threads.filter { mark ->
            mark.anchor.blockId == block.id && (mark.anchor is CommentAnchor.Block ||
                (mark.anchor is CommentAnchor.Text && (mark.start == null || mark.end == null || (block.body !is Body.Text && block.body !is Body.Code))))
        }
    }
    val active = threads.any { it.threadId == host.activeThreadId }
    val agentLabel = host.agentChanges[block.id]
    var fresh by remember(agentLabel) { mutableStateOf(agentLabel != null) }
    LaunchedEffect(agentLabel) {
        if (agentLabel != null) {
            delay(5_000)
            fresh = false
        }
    }
    val hovered by remember(block.id) { derivedStateOf { controller.hoveredBlock == block.id } }
    val agentAlpha by animateFloatAsState(
        when {
            agentLabel == null -> 0f
            fresh -> 1f
            hovered -> 0.5f
            else -> 0f
        },
        tween(600),
    )
    Box(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates ->
                val area = controller.geometry.area
                if (area != null && area.isAttached && coordinates.isAttached) {
                    controller.geometry.setBlock(block.id, area.localBoundingBoxOf(coordinates, clipBounds = false))
                }
            }
            .drawWithContent {
                if (active) drawRect(styles.mark)
                drawContent()
                if (threads.isNotEmpty()) drawRect(styles.warn, size = Size(3.dp.toPx(), size.height))
                if (agentAlpha > 0f) {
                    drawRoundRect(
                        styles.agent.copy(alpha = agentAlpha),
                        Offset(-14.dp.toPx(), 2.dp.toPx()),
                        Size(3.dp.toPx(), size.height - 4.dp.toPx()),
                        CornerRadius(2.dp.toPx()),
                    )
                }
                if (selected) {
                    val inset = -2.dp.toPx() - 1.dp.toPx()
                    drawRoundRect(
                        styles.focus,
                        Offset(inset, inset),
                        Size(size.width - 2 * inset, size.height - 2 * inset),
                        CornerRadius(4.dp.toPx()),
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
            .then(if (agentLabel != null) Modifier.semantics { stateDescription = agentLabel } else Modifier),
    ) {
        BlockContent(controller, block, ordinal, clipboard, styles)
    }
}

@Composable
private fun BlockContent(controller: EditorController, block: DocBlock, ordinal: Int?, clipboard: EditorClipboard, styles: EditorStyles) {
    when (block.type) {
        in BlockTypes.TEXT -> if (block.body is Body.Text) TextBlockView(controller, block, ordinal, clipboard, styles) else OpaqueView(block, styles)
        BlockTypes.CODE -> if (block.body is Body.Code) {
            Box(Modifier.padding(vertical = 2.dp)) { DiagramCodeBlock(controller, block, clipboard) }
        } else {
            OpaqueView(block, styles)
        }
        BlockTypes.TABLE -> if (block.table != null) TableView(controller, block, clipboard, styles) else OpaqueView(block, styles)
        BlockTypes.DIVIDER -> DividerView(controller, block, styles)
        BlockTypes.IMAGE, BlockTypes.DRAWING -> MediaView(controller, block)
        else -> OpaqueView(block, styles)
    }
}

/**
 * Every text kind shares one layout and one field call site, so turning a paragraph into a heading or
 * list keeps the same text field: focus, keyboard and composition stay put.
 */
@Composable
private fun TextBlockView(controller: EditorController, block: DocBlock, ordinal: Int?, clipboard: EditorClipboard, styles: EditorStyles) {
    val field = FieldRef(block.id)
    val holdsCaret by remember(field) { derivedStateOf { controller.state.caret?.field == field } }
    val done = block.type == BlockTypes.LIST_ITEM && block.style == "task" && block.checked
    val style = when {
        block.type == BlockTypes.HEADING -> styles.heading(block.level)
        block.type == BlockTypes.QUOTE -> styles.body.copy(color = styles.muted)
        done -> styles.body.copy(color = styles.muted, textDecoration = TextDecoration.LineThrough)
        else -> styles.body
    }
    val placeholder = if (!controller.readOnly && block.type == BlockTypes.PARAGRAPH && holdsCaret) PARAGRAPH_PLACEHOLDER else null
    val list = block.type == BlockTypes.LIST_ITEM
    val callout = block.type == BlockTypes.CALLOUT
    val accent = styles.calloutColor(block.kind)
    val frame = when (block.type) {
        BlockTypes.LIST_ITEM -> Modifier.padding(start = (block.depth * 26).dp, top = 2.dp, bottom = 2.dp)
        BlockTypes.QUOTE -> Modifier
            .drawBehind { drawRect(styles.edge, size = Size(3.dp.toPx(), size.height)) }
            .padding(start = 19.dp, top = 2.dp, bottom = 2.dp)
        BlockTypes.CALLOUT -> Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(styles.sunken)
            .drawBehind { drawRect(accent, size = Size(4.dp.toPx(), size.height)) }
            .padding(start = 18.dp, end = 14.dp, top = 10.dp, bottom = 10.dp)
        else -> Modifier.padding(vertical = 2.dp)
    }
    // Keep the field call site fixed: a replaced field reports its stale text on blur ("- " after the list
    // shortcut cleared it), which would write the shortcut back into the new list item.
    Row(Modifier.fillMaxWidth().then(frame), horizontalArrangement = Arrangement.spacedBy(if (list) 8.dp else 0.dp)) {
        if (list) {
            when (block.style) {
                "task" -> TaskCheck(controller, block, styles)
                "numbered" -> Text(
                    "${ordinal ?: 1}.",
                    style = styles.body.copy(color = styles.muted, textAlign = TextAlign.End, fontFeatureSettings = "tnum"),
                    modifier = Modifier.width(18.dp),
                    softWrap = false,
                )
                else -> Text(
                    listOf("•", "◦", "▪")[block.depth % 3],
                    style = styles.body.copy(color = styles.muted, textAlign = TextAlign.End),
                    modifier = Modifier.width(18.dp),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (callout) CalloutKind(controller, block, styles)
            EditorTextField(controller, field, block.rich, style, clipboard, Modifier.fillMaxWidth(), placeholder = placeholder)
        }
    }
}

/** The task checkbox: 16px, the text color when checked, nudged 2px down like the web's translateY(2px). */
@Composable
private fun TaskCheck(controller: EditorController, block: DocBlock, styles: EditorStyles) {
    val checked = block.checked
    val enabled = !controller.readOnly
    Box(
        Modifier
            .width(16.dp)
            .padding(top = 7.dp)
            .size(16.dp)
            .clip(RoundedCornerShape(3.dp))
            .semantics {
                role = Role.Checkbox
                stateDescription = if (checked) "완료" else "미완료"
                contentDescription = "체크리스트 항목"
            }
            .clickable(enabled = enabled) { controller.run { engine, state -> engine.setChecked(state, block.id, !checked) } },
    ) {
        Canvas(Modifier.size(16.dp)) {
            val radius = CornerRadius(3.dp.toPx())
            if (checked) {
                drawRoundRect(styles.ink, cornerRadius = radius)
                val stroke = 2.dp.toPx()
                drawLine(styles.paper, Offset(size.width * 0.25f, size.height * 0.52f), Offset(size.width * 0.43f, size.height * 0.7f), stroke, StrokeCap.Round)
                drawLine(styles.paper, Offset(size.width * 0.43f, size.height * 0.7f), Offset(size.width * 0.76f, size.height * 0.32f), stroke, StrokeCap.Round)
            } else {
                drawRoundRect(styles.paper, cornerRadius = radius)
                drawRoundRect(styles.edge, cornerRadius = radius, style = Stroke(1.dp.toPx()))
            }
        }
    }
}

/** The callout kind: a borderless select while editing, a plain label while reading. */
@Composable
private fun CalloutKind(controller: EditorController, block: DocBlock, styles: EditorStyles) {
    var menu by remember { mutableStateOf(false) }
    val label = CALLOUT_LABELS[block.kind] ?: block.kind.uppercase()
    if (controller.readOnly) {
        Text(label, style = styles.calloutKind)
        return
    }
    Box {
        Row(
            Modifier
                .semantics { contentDescription = "콜아웃 종류" }
                .clickable(role = Role.DropdownList) { menu = true },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = styles.calloutKind)
            Icon(AppIcons.ExpandMore, null, Modifier.size(12.dp), tint = styles.muted)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            CALLOUT_KINDS.forEach { kind ->
                DropdownMenuItem(text = { Text(CALLOUT_LABELS.getValue(kind), style = styles.menu) }, onClick = {
                    menu = false
                    controller.run { engine, state -> engine.setAttr(state, block.id, "kind", kind).copy(kind = EditKind.Structure) }
                })
            }
        }
    }
}

/** `.divider`: 12px above and below a 1px --border-strong line; a click selects it. */
@Composable
private fun DividerView(controller: EditorController, block: DocBlock, styles: EditorStyles) {
    Box(
        Modifier
            .fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { controller.selectBlock(block.id, extend = false) }
            .padding(vertical = 12.dp + 2.dp)
            .height(1.dp)
            .background(styles.edge),
    )
}

/**
 * The table: 14.5px text, cells at least 80px wide with 6/10 padding and --border-strong lines, the
 * first row on --bg-sunken in weight 600, at least the full width and scrolling sideways past it. A drag
 * from one cell into another or a Shift+click selects a rectangle of cells.
 */
@Composable
private fun TableView(controller: EditorController, block: DocBlock, clipboard: EditorClipboard, styles: EditorStyles) {
    val table = block.table ?: return
    // Cell boxes for the pointer handler only; plain maps, so layout callbacks never invalidate anything.
    val cells = remember(block.id) { HashMap<FieldRef, Rect>() }
    val tableCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val selection = controller.state.selection
    val range = (selection as? Selection.Cells)?.takeIf { it.blockId == block.id }?.let { EditorEngine().cellRange(controller.state, it) }
    val marked = remember(controller.host.threads, block.id) {
        controller.host.threads.mapNotNull { mark -> (mark.anchor as? CommentAnchor.Cell)?.takeIf { it.blockId == block.id }?.let { it to mark.threadId } }
    }
    fun cellAt(position: Offset): FieldRef? = cells.entries.firstOrNull { it.value.contains(position) }?.key
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        val columnWidth = maxOf(100.dp, maxWidth / table.columns.size.coerceAtLeast(1))
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Column(
                Modifier
                    .onGloballyPositioned { tableCoordinates[0] = it }
                    .drawBehind {
                        // The outer top and left lines; every cell draws its own right and bottom line.
                        drawRect(styles.edge, size = Size(size.width, 1.dp.toPx()))
                        drawRect(styles.edge, size = Size(1.dp.toPx(), size.height))
                    }
                    .pointerInput(block.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val start = cellAt(down.position) ?: return@awaitEachGesture
                            val caret = controller.state.caret?.field
                            if (currentEvent.keyboardModifiers.isShiftPressed && caret != null && caret.isCell && caret.blockId == block.id && caret != start) {
                                down.consume()
                                controller.selectCells(caret, start)
                                return@awaitEachGesture
                            }
                            var selecting = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val over = cellAt(change.position)
                                if (over != null && (selecting || over != start)) {
                                    selecting = true
                                    change.consume()
                                    controller.selectCells(start, over)
                                }
                            }
                        }
                    },
            ) {
                table.rows.forEachIndexed { rowIndex, row ->
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        table.columns.forEachIndexed { columnIndex, column ->
                            val field = FieldRef(block.id, row.id, column.id)
                            val header = rowIndex == 0
                            val align = when (column.align) {
                                "center" -> TextAlign.Center
                                "right" -> TextAlign.End
                                "left" -> TextAlign.Start
                                else -> TextAlign.Start
                            }
                            val threadIds = marked.filter { (anchor, _) -> anchor.rowId == row.id && anchor.columnId == column.id }.map { it.second }
                            val activeCell = controller.host.activeThreadId in threadIds
                            val inRange = range?.contains(rowIndex, columnIndex) == true
                            val style = styles.cell.copy(textAlign = align, fontWeight = if (header) FontWeight.W600 else null)
                            val hover = remember(field) { MutableInteractionSource() }
                            val cellHovered by hover.collectIsHoveredAsState()
                            Box(
                                Modifier
                                    .width(columnWidth)
                                    .fillMaxHeight()
                                    .onGloballyPositioned { coordinates ->
                                        tableCoordinates[0]?.takeIf { it.isAttached && coordinates.isAttached }?.let {
                                            cells[field] = it.localBoundingBoxOf(coordinates, clipBounds = false)
                                        }
                                    }
                                    .hoverable(hover)
                                    .drawBehind {
                                        if (header) drawRect(styles.sunken)
                                        if (threadIds.isNotEmpty()) {
                                            drawRect(if (activeCell) styles.markActive else styles.mark)
                                            val inset = 2.dp.toPx()
                                            drawRect(styles.warn, Offset(inset / 2, inset / 2), Size(size.width - inset, size.height - inset), style = Stroke(inset))
                                        }
                                        if (inRange) drawRect(styles.focus.copy(alpha = 0.14f))
                                        val line = 1.dp.toPx()
                                        drawRect(styles.edge, Offset(size.width - line, 0f), Size(line, size.height))
                                        drawRect(styles.edge, Offset(0f, size.height - line), Size(size.width, line))
                                    }
                                    .padding(start = 10.dp, end = 11.dp, top = 6.dp, bottom = 7.dp),
                            ) {
                                EditorTextField(controller, field, row.cells[columnIndex].rich, style, clipboard, Modifier.fillMaxWidth())
                                if (cellHovered && controller.host.onComment != null) {
                                    CellCommentButton(styles, Modifier.align(Alignment.TopEnd).offset(x = 7.dp, y = (-4).dp)) {
                                        controller.commentOnCell(field)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** `.cell-comment-btn`: 20px, top right of the hovered cell. */
@Composable
private fun CellCommentButton(styles: EditorStyles, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(20.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(styles.paper)
            .border(1.dp, styles.line, RoundedCornerShape(4.dp))
            .semantics { contentDescription = "셀에 댓글" }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.Comment, null, Modifier.size(12.dp), tint = styles.muted)
    }
}

/** Images, mockups and drawings come from the media integration; reading leaves out the edit callback. */
@Composable
private fun MediaView(controller: EditorController, block: DocBlock) {
    val editorBlock = block.editorBlock
    MediaBlock(
        editorBlock,
        Modifier.fillMaxWidth(),
        onChange = if (controller.readOnly) null else { updated ->
            controller.run { _, state ->
                val decoded = DocBlock.decode(updated)
                Edit(state.withBlock(decoded), EditKind.Typing, FieldRef(block.id, "@media"))
            }
        },
    )
}

/** Blocks this app cannot show (newer types) are kept exactly as they are. */
@Composable
private fun OpaqueView(block: DocBlock, styles: EditorStyles) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .border(1.dp, styles.line, RoundedCornerShape(6.dp))
            .padding(12.dp),
    ) {
        Text(
            "이 앱에서 편집할 수 없는 블록 (${block.type}) · 내용은 그대로 보존됩니다",
            style = TextStyle(fontFamily = styles.family, fontSize = styles.small.fontSize, color = styles.muted),
        )
    }
}

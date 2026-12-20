package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons

/** `.floating-toolbar`: 3px padding, a 1px --border line, radius 6, elevated paper with the web shadow. */
@Composable
private fun FloatingBar(styles: EditorStyles, modifier: Modifier = Modifier, label: String, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier
            .shadow(8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
            .clip(shape)
            .background(styles.paper)
            .border(1.dp, styles.line, shape)
            .padding(3.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** `.toolbar-btn`: 28px tall, 7px sides, 13px weight 600; active and hovered on --bg-hover. */
@Composable
private fun ToolbarButton(
    styles: EditorStyles,
    label: String,
    onClick: () -> Unit,
    active: Boolean = false,
    enabled: Boolean = true,
    primary: Boolean = false,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background = when {
        primary && hovered -> styles.muted
        primary -> styles.ink
        (hovered && enabled) || active -> styles.wash
        else -> Color.Transparent
    }
    Row(
        Modifier
            .heightIn(min = 28.dp)
            .widthIn(min = 28.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .hoverable(interaction)
            .semantics {
                contentDescription = label
                if (active) selected = true
            }
            // A focusable button would take focus from the text field on press, and a blurred field drops its
            // selection, so the toolbar would vanish before the click lands (the web keeps it with mousedown
            // preventDefault).
            .focusProperties { canFocus = false }
            .clickable(enabled = enabled, role = Role.Button, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 7.dp)
            .then(if (enabled) Modifier else Modifier.background(Color.Transparent)),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides when {
                primary -> styles.paper
                !enabled -> styles.ink.copy(alpha = 0.4f)
                else -> styles.ink
            },
        ) { content() }
    }
}

@Composable
private fun ButtonText(text: String, styles: EditorStyles, color: Color = androidx.compose.material3.LocalContentColor.current) {
    Text(text, style = styles.button.copy(color = color))
}

@Composable
private fun Separator(styles: EditorStyles) {
    Box(Modifier.padding(horizontal = 3.dp).width(1.dp).height(18.dp).background(styles.line))
}

/**
 * The toolbar over a text selection (web SelectionToolbar): 댓글 (or 여기에 다시 달기), then B, I, S, `<>`
 * and the link button while editing. It sits 44px above and 8px left of the selection start.
 */
@Composable
internal fun SelectionToolbar(controller: EditorController, styles: EditorStyles) {
    val caret = controller.state.caret ?: return
    if (caret.collapsed) return
    val host = controller.host
    val editable = !controller.readOnly
    if (editable && controller.focusedField != caret.field) return
    val commenting = host.onComment != null || host.reanchoring
    if (!editable && !commenting) return
    val marks = controller.activeMarks
    val link = controller.linkActive()
    Box(
        Modifier.offset {
            controller.geometry.version
            val rect = controller.geometry.caretRect(caret.field, caret.min) ?: return@offset IntOffset(-10_000, -10_000)
            IntOffset(maxOf(rect.left - 8.dp.toPx(), 0f).roundToInt(), maxOf(rect.top - 44.dp.toPx(), 0f).roundToInt())
        },
    ) {
        FloatingBar(styles, label = "선택한 텍스트") {
            if (host.reanchoring) {
                ToolbarButton(styles, "여기에 다시 달기", controller::comment, primary = true) { ButtonText("여기에 다시 달기", styles) }
            } else if (host.onComment != null) {
                ToolbarButton(styles, "댓글 (⌘⌥M)", controller::comment, primary = true) {
                    Icon(AppIcons.Comment, null, Modifier.size(14.dp))
                    ButtonText("댓글", styles)
                }
            }
            if (editable) {
                if (commenting) Separator(styles)
                MarkButton(controller, styles, "굵게", "B", Marks.BOLD, marks)
                MarkButton(controller, styles, "기울임", "I", Marks.ITALIC, marks)
                MarkButton(controller, styles, "취소선", "S", Marks.STRIKE, marks)
                MarkButton(controller, styles, "코드", "<>", Marks.CODE, marks)
                ToolbarButton(styles, "링크", controller::toggleLink, active = link) { Icon(AppIcons.Link, null, Modifier.size(14.dp)) }
            }
        }
    }
}

@Composable
private fun MarkButton(controller: EditorController, styles: EditorStyles, label: String, text: String, mark: Int, active: Int) {
    ToolbarButton(styles, label, { controller.run { engine, state -> engine.toggleMark(state, mark) } }, active = active and mark != 0) {
        ButtonText(text, styles)
    }
}

private val ALIGN_LABELS = listOf("none" to "기본", "left" to "왼쪽", "center" to "가운데", "right" to "오른쪽")

/** The table toolbar (web TableToolbar): 42px above the table while the caret or a cell selection is in it. */
@Composable
internal fun TableToolbar(controller: EditorController, styles: EditorStyles) {
    if (controller.readOnly) return
    val state = controller.state
    val blockId = when (val selection = state.selection) {
        is Selection.Caret -> selection.field.takeIf { it.isCell }?.blockId
        is Selection.Cells -> selection.blockId
        else -> null
    } ?: return
    val (row, column) = controller.tableCell ?: return
    val table = state.block(blockId)?.table ?: return
    val align = table.columns.getOrNull(column)?.align ?: "none"
    Box(
        Modifier.offset {
            controller.geometry.version
            val rect = controller.geometry.block(blockId) ?: return@offset IntOffset(-10_000, -10_000)
            IntOffset(0, maxOf(rect.top - 42.dp.toPx(), 0f).roundToInt())
        },
    ) {
        FloatingBar(styles, label = "표 편집") {
            Text("행", style = styles.small, modifier = Modifier.padding(horizontal = 4.dp))
            ToolbarButton(styles, "위에 행 추가", { controller.tableOp(TableOp.InsertRowAbove) }, enabled = row != 0) { ButtonText("↑+", styles) }
            ToolbarButton(styles, "아래에 행 추가", { controller.tableOp(TableOp.InsertRowBelow) }) { ButtonText("↓+", styles) }
            ToolbarButton(styles, "행 위로", { controller.tableOp(TableOp.MoveRowUp) }) { ButtonText("▲", styles) }
            ToolbarButton(styles, "행 아래로", { controller.tableOp(TableOp.MoveRowDown) }) { ButtonText("▼", styles) }
            ToolbarButton(styles, "행 삭제", { controller.tableOp(TableOp.DeleteRow) }) { Icon(AppIcons.Trash, null, Modifier.size(13.dp)) }
            Separator(styles)
            Text("열", style = styles.small, modifier = Modifier.padding(horizontal = 4.dp))
            ToolbarButton(styles, "왼쪽에 열 추가", { controller.tableOp(TableOp.InsertColumnLeft) }) { ButtonText("←+", styles) }
            ToolbarButton(styles, "오른쪽에 열 추가", { controller.tableOp(TableOp.InsertColumnRight) }) { ButtonText("→+", styles) }
            ToolbarButton(styles, "열 왼쪽으로", { controller.tableOp(TableOp.MoveColumnLeft) }) { ButtonText("◀", styles) }
            ToolbarButton(styles, "열 오른쪽으로", { controller.tableOp(TableOp.MoveColumnRight) }) { ButtonText("▶", styles) }
            ToolbarButton(styles, "열 삭제", { controller.tableOp(TableOp.DeleteColumn) }) { Icon(AppIcons.Trash, null, Modifier.size(13.dp)) }
            AlignSelect(controller, styles, align)
        }
    }
}

/** `.toolbar-select` 「정렬: …」. */
@Composable
private fun AlignSelect(controller: EditorController, styles: EditorStyles, align: String) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    Box {
        Row(
            Modifier
                .height(28.dp)
                .clip(shape)
                .background(styles.paper)
                .border(1.dp, styles.line, shape)
                .semantics { contentDescription = "열 정렬" }
                .clickable(role = Role.DropdownList) { open = true }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("정렬: " + (ALIGN_LABELS.firstOrNull { it.first == align }?.second ?: "기본"), style = styles.small.copy(color = styles.ink))
            Icon(AppIcons.ExpandMore, null, Modifier.size(12.dp), tint = styles.muted)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ALIGN_LABELS.forEach { (value, label) ->
                DropdownMenuItem(text = { Text("정렬: $label", style = styles.menu) }, onClick = {
                    open = false
                    controller.setColumnAlign(value)
                })
            }
        }
    }
}

/**
 * The block handle (web BlockHandle): + 아래에 블록 추가, ⠿ 끌어서 이동 and ⋯ 블록 메뉴, beside the hovered
 * block in the left gutter. While reading only the menu shows, and only when it has something in it.
 */
@Composable
internal fun BlockHandle(controller: EditorController, styles: EditorStyles, gutters: EditorGutters) {
    val handleOffset = gutters.handle ?: return
    val blockId = controller.menuBlock ?: controller.dragging ?: controller.hoveredBlock ?: return
    if (controller.state.block(blockId) == null) return
    val host = controller.host
    val editable = !controller.readOnly
    val actions = host.onComment != null || host.onCopyBlockLink != null
    if (!editable && !actions) return
    var handleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        Modifier
            .offset {
                controller.geometry.version
                val rect = controller.geometry.block(blockId) ?: return@offset IntOffset(-10_000, -10_000)
                IntOffset(-handleOffset.roundToPx(), rect.top.roundToInt())
            }
            .onGloballyPositioned { handleCoordinates = it },
    ) {
        Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            if (editable) {
                if (gutters.plus) HandleButton(styles, AppIcons.Add, "아래에 블록 추가") { controller.insertBelow(blockId) }
                HandleButton(
                    styles,
                    AppIcons.Drag,
                    "끌어서 이동",
                    Modifier
                        .pointerHoverIcon(PointerIcon.Hand)
                        .pointerInput(blockId) {
                            var y = 0f
                            detectDragGestures(
                                onDragStart = { start ->
                                    controller.dragging = blockId
                                    y = pointerY(controller, handleCoordinates, start)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    y += amount.y
                                    controller.dropIndex = controller.geometry.dropIndex(controller.state.blocks.map { it.id }, y)
                                },
                                onDragEnd = {
                                    val index = controller.dropIndex
                                    controller.dragging = null
                                    controller.dropIndex = null
                                    if (index != null) controller.drop(blockId, index)
                                },
                                onDragCancel = {
                                    controller.dragging = null
                                    controller.dropIndex = null
                                },
                            )
                        },
                ) { controller.selectBlock(blockId, extend = false) }
            }
            Box {
                HandleButton(styles, AppIcons.More, "블록 메뉴") { controller.menuBlock = if (controller.menuBlock == blockId) null else blockId }
                if (controller.menuBlock == blockId) BlockMenu(controller, styles, blockId)
            }
        }
    }
}

private fun pointerY(controller: EditorController, handle: LayoutCoordinates?, start: Offset): Float {
    val area = controller.geometry.area ?: return start.y
    if (handle == null || !handle.isAttached || !area.isAttached) return start.y
    return area.localPositionOf(handle, start).y
}

/** `.handle-btn`: 26px, radius 4, --text-faint; hovered on --bg-hover with the text color. */
@Composable
private fun HandleButton(styles: EditorStyles, icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier
            .size(26.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (hovered) styles.wash else Color.Transparent)
            .hoverable(interaction)
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = if (hovered) styles.ink else styles.muted)
    }
}

/** The ⋯ menu: 블록에 댓글, 블록 링크 복사, then 위로 이동, 아래로 이동 and 삭제 while editing. */
@Composable
private fun BlockMenu(controller: EditorController, styles: EditorStyles, blockId: String) {
    val host = controller.host
    val editable = !controller.readOnly
    Popover(styles, IntOffset(0, 30), onDismiss = { controller.menuBlock = null }) {
        var any = false
        if (host.onComment != null) {
            any = true
            MenuItem(styles, "블록에 댓글", AppIcons.Comment) {
                controller.menuBlock = null
                controller.commentOnBlock(blockId)
            }
        }
        host.onCopyBlockLink?.let { copy ->
            any = true
            MenuItem(styles, "블록 링크 복사", AppIcons.Link) {
                controller.menuBlock = null
                copy(blockId)
            }
        }
        if (editable) {
            if (any) Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(styles.line))
            MenuItem(styles, "위로 이동") { controller.moveBlock(blockId, -1) }
            MenuItem(styles, "아래로 이동") { controller.moveBlock(blockId, 1) }
            MenuItem(styles, "삭제", AppIcons.Trash, danger = true) {
                controller.menuBlock = null
                controller.hoveredBlock = null
                controller.deleteBlock(blockId)
            }
        }
    }
}

/** `.popover`: at least 220px, 4px padding, --border, radius 10, elevated with the web shadow. */
@Composable
private fun Popover(styles: EditorStyles, offset: IntOffset, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Popup(offset = offset, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier
                .widthIn(min = 220.dp)
                .shadow(12.dp, shape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
                .clip(shape)
                .background(styles.paper)
                .border(1.dp, styles.line, shape)
                .padding(4.dp),
        ) { content() }
    }
}

/** `.menu-item`: 6/10 padding, 14px, radius 6, an optional 14px icon, hint right-aligned in 12px faint. */
@Composable
private fun MenuItem(
    styles: EditorStyles,
    label: String,
    icon: ImageVector? = null,
    danger: Boolean = false,
    selected: Boolean = false,
    hint: String? = null,
    width: Dp? = null,
    onHover: () -> Unit = {},
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    LaunchedEffect(hovered) { if (hovered) onHover() }
    val color = if (danger) styles.danger else styles.ink
    Row(
        Modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .clip(RoundedCornerShape(6.dp))
            .background(if (hovered || selected) styles.wash else Color.Transparent)
            .hoverable(interaction)
            .semantics { if (selected) this.selected = true }
            .clickable(role = Role.Button, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint = color)
        Text(label, style = styles.menu.copy(color = color), modifier = Modifier.weight(1f, fill = false))
        if (hint != null) {
            Spacer(Modifier.weight(1f))
            Text(hint, style = styles.small)
        }
    }
}

/** Places the suggestion popup 6px under the caret, or above it when the window has no room below. */
private class CaretPopupPosition(private val caretTop: Int, private val caretBottom: Int, private val caretLeft: Int, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val below = anchorBounds.top + caretBottom + gap
        val top = if (below + popupContentSize.height > windowSize.height) {
            maxOf(8, anchorBounds.top + caretTop - gap - popupContentSize.height)
        } else {
            below
        }
        val left = (anchorBounds.left + caretLeft).coerceIn(8, maxOf(8, windowSize.width - popupContentSize.width - 8))
        return IntOffset(left, top)
    }
}

/**
 * The suggestion popup (web SuggestionPopup): 260px wide, at most 320px tall, its title, the rows with
 * hints, and 「결과 없음」 or 「찾는 중…」. It never takes focus, so typing goes on in the field.
 */
@Composable
internal fun SuggestionPopup(controller: EditorController, styles: EditorStyles) {
    val query = controller.suggestion() ?: return
    if (controller.focusedField != query.field) return
    val search = controller.host.searchDocuments
    if (query.kind == SuggestionKind.DocLink && search != null) {
        LaunchedEffect(query.query) {
            controller.docResults = query.query to search(query.query)
        }
    }
    val loading = query.kind == SuggestionKind.DocLink && controller.docResults?.first != query.query
    val entries = controller.suggestionEntries(query)
    val index = controller.suggestionIndex.coerceIn(0, maxOf(0, entries.lastIndex))
    val caret = controller.geometry.caretRect(query.field, query.start) ?: return
    val density = androidx.compose.ui.platform.LocalDensity.current
    val position = with(density) { CaretPopupPosition(caret.top.roundToInt(), caret.bottom.roundToInt(), caret.left.roundToInt(), 6.dp.roundToPx()) }
    val shape = RoundedCornerShape(10.dp)
    Popup(popupPositionProvider = position, onDismissRequest = { controller.dismissSuggestion(query) }, properties = PopupProperties(focusable = false)) {
        Column(
            Modifier
                .width(260.dp)
                .heightIn(max = 320.dp)
                .shadow(12.dp, shape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
                .clip(shape)
                .background(styles.paper)
                .border(1.dp, styles.line, shape)
                .padding(4.dp)
                .verticalScroll(rememberScrollState())
                .semantics { contentDescription = query.kind.title },
        ) {
            Text(
                query.kind.title,
                style = styles.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.W700),
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 2.dp),
            )
            if (entries.isEmpty()) {
                Text(
                    if (loading) "찾는 중…" else "결과 없음",
                    style = styles.small.copy(fontSize = styles.button.fontSize),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            entries.forEachIndexed { position, entry ->
                MenuItem(
                    styles,
                    entry.label,
                    selected = position == index,
                    hint = entry.hint,
                    onHover = { controller.suggestionIndex = position },
                    onClick = entry.pick,
                )
            }
        }
    }
}

/** The drop line while a block is dragged: 2px in the focus color, like the web's Dropcursor. */
@Composable
internal fun DropLine(controller: EditorController, styles: EditorStyles) {
    val index = controller.dropIndex ?: return
    controller.dragging ?: return
    Box(
        Modifier
            .offset {
                controller.geometry.version
                val y = controller.geometry.dropLine(controller.state.blocks.map { it.id }, index) ?: return@offset IntOffset(-10_000, -10_000)
                IntOffset(0, (y - 1.dp.toPx()).roundToInt())
            }
            .fillMaxWidth()
            .height(2.dp)
            .background(styles.focus),
    )
}

/**
 * The web asks for a link with window.prompt('링크 주소 (문서 링크는 [[ 로 넣을 수 있습니다)', 'https://');
 * this is the same question as a small dialog.
 */
@Composable
internal fun LinkDialog(controller: EditorController) {
    val draft = controller.linkDraft ?: return
    var href by remember(draft) { mutableStateOf(draft.href) }
    AlertDialog(
        onDismissRequest = { controller.linkDraft = null },
        text = {
            OutlinedTextField(
                value = href,
                onValueChange = { href = it.replace("\n", "") },
                singleLine = true,
                label = { Text("링크 주소 (문서 링크는 [[ 로 넣을 수 있습니다)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { controller.applyLink(href) }),
                modifier = Modifier.width(360.dp),
            )
        },
        confirmButton = { TextButton(onClick = { controller.applyLink(href) }) { Text("확인") } },
        dismissButton = { TextButton(onClick = { controller.linkDraft = null }) { Text("취소") } },
    )
}

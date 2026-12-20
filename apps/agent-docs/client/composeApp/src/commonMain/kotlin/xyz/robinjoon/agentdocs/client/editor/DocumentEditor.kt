package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import xyz.robinjoon.agentdocs.client.editor.media.InsertMedia
import xyz.robinjoon.agentdocs.client.editor.media.rememberAssetDownload
import xyz.robinjoon.agentdocs.client.editor.media.rememberMediaInsert

/** `--reading-width`: the body column of a document. */
private val ReadingWidth = 760.dp

/**
 * The block editor, laid out like the web document body: the `.doc-main` gutters for the window width,
 * a reading column of at most 760dp, the block handle in the left gutter and toolbars that float over
 * the text. Pass the full width; [contentPadding] adds to the gutters.
 *
 * The host owns saving: every change arrives through [onChange] as the full block list, and that same
 * list should come back as [blocks] (see [EditorBlock] for the contract). The editor scrolls on its own,
 * so give it a bounded height; [header] and [footer] scroll with the body. Wrap it in
 * `editor.media.MediaContext` so images, drawings and the "/" media items work.
 */
@Composable
fun DocumentEditor(
    documentId: String,
    blocks: List<EditorBlock>,
    onChange: (List<EditorBlock>) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    header: @Composable () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
    host: EditorHost = EditorHost.None,
    footer: @Composable () -> Unit = {},
) {
    val controller = remember(documentId) { EditorController(blocks) }
    val latestOnChange by rememberUpdatedState(onChange)
    controller.onChange = { latestOnChange(it) }
    // Handed over before the blocks compose so they see them at once. Read without observation: the editor must
    // not subscribe to its own write, or a host built anew on every recomposition would recompose it forever.
    Snapshot.withoutReadObservation {
        if (controller.readOnly != readOnly) controller.readOnly = readOnly
        if (controller.host !== host) controller.host = host
    }
    LaunchedEffect(controller, blocks) { controller.syncExternal(blocks) }

    val uriHandler = LocalUriHandler.current
    controller.openUri = { uriHandler.openUri(it) }
    controller.downloadAsset = rememberAssetDownload()
    controller.insertMedia = rememberMediaInsert()

    // quality-exception: Clipboard, the replacement, is suspend-only and has no common plain-text read; the editor needs synchronous text for key handlers.
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val clipboard = remember(clipboardManager) { SystemClipboard(clipboardManager) }
    val platformToolbar = LocalTextToolbar.current
    val toolbar = remember(platformToolbar, controller, clipboard) { EditorTextToolbar(platformToolbar, controller, clipboard) }
    val rootFocus = remember { FocusRequester() }
    val rootRequests = controller.rootFocusRequests
    LaunchedEffect(rootRequests) {
        if (rootRequests > 0) rootFocus.tryRequestFocus()
    }
    val styles = rememberEditorStyles()
    val gutters = rememberEditorGutters()
    val scrollTarget = host.scrollToBlock
    val threadTarget = host.threads.firstOrNull { it.threadId == host.activeThreadId }?.anchor?.blockId

    CompositionLocalProvider(LocalTextToolbar provides toolbar) {
        Box(
            modifier
                .focusRequester(rootFocus)
                .onKeyEvent { controller.handleBlockKey(it, clipboard) }
                .focusable(),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(contentPadding)
                    .padding(top = gutters.top, bottom = gutters.bottom),
            ) {
                ReadingColumn(gutters) { header() }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .pointerInput(controller) {
                            // The handle follows the block under the pointer, as the web's mousemove does, and
                            // stays put while its menu is open or a block is dragged.
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (controller.menuBlock != null || controller.dragging != null) continue
                                    when (event.type) {
                                        PointerEventType.Move, PointerEventType.Enter -> {
                                            val y = event.changes.firstOrNull()?.position?.y ?: continue
                                            controller.hoveredBlock = controller.geometry.blockAt(controller.state.blocks.map { it.id }, y)
                                        }
                                        PointerEventType.Exit -> controller.hoveredBlock = null
                                    }
                                }
                            }
                        },
                ) {
                    ReadingColumn(gutters) {
                        Box(Modifier.fillMaxWidth().onGloballyPositioned { controller.geometry.area = it }) {
                            Column(Modifier.fillMaxWidth()) {
                                val state = controller.state
                                val selected = if (state.selection is Selection.Blocks) state.selectedBlockIds().toSet() else emptySet()
                                val ordinals = controller.ordinals()
                                var previousBottom: Dp? = null
                                for (block in state.blocks) {
                                    val (top, bottom) = blockMargins(block, styles)
                                    // CSS margins between blocks collapse to the larger one; the first block has none above.
                                    val gap = previousBottom?.let { maxOf(it, top) } ?: 0.dp
                                    previousBottom = bottom
                                    key(block.id) {
                                        val reveal = remember { BringIntoViewRequester() }
                                        LaunchedEffect(scrollTarget, threadTarget) {
                                            if (block.id == scrollTarget || block.id == threadTarget) reveal.bringIntoView()
                                        }
                                        BlockRow(
                                            controller, block, ordinals[block.id], block.id in selected, clipboard,
                                            Modifier.padding(top = gap).bringIntoViewRequester(reveal),
                                        )
                                    }
                                }
                            }
                            DropLine(controller, styles)
                            TableToolbar(controller, styles)
                            SelectionToolbar(controller, styles)
                            BlockHandle(controller, styles, gutters)
                        }
                    }
                }
                ReadingColumn(gutters) {
                    Column {
                        // `.doc-editor` keeps 120px below the last block; a click there continues the document.
                        Spacer(
                            Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { controller.focusEnd() },
                        )
                        footer()
                    }
                }
            }
            SuggestionPopup(controller, styles)
            LinkDialog(controller)
            // Always composed while editing so dropped files and the "/" media items have somewhere to land.
            if (!readOnly) {
                InsertMedia { inserted -> controller.run { engine, state -> engine.insertBlock(state, DocBlock.decode(inserted)) } }
            }
        }
    }
}

/** `.doc-main` padding around `.doc-body`, a centered column at most 760dp wide. */
@Composable
private fun ReadingColumn(gutters: EditorGutters, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().padding(start = gutters.start, end = gutters.end), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = ReadingWidth).fillMaxWidth(), content = content)
    }
}

// quality-exception: same reason as LocalClipboardManager above; only this adapter touches the deprecated ClipboardManager.
@Suppress("DEPRECATION")
private class SystemClipboard(private val manager: ClipboardManager) : EditorClipboard {
    override fun setText(text: String) = manager.setText(AnnotatedString(text))

    override fun getText(): String? = manager.getText()?.text
}

/**
 * Routes the touch selection menu's copy, cut and paste through the editor, so copied text carries
 * markdown and pasted text becomes blocks, the same as the keyboard shortcuts.
 */
private class EditorTextToolbar(
    private val platform: TextToolbar,
    private val controller: EditorController,
    private val clipboard: EditorClipboard,
) : TextToolbar {
    override val status: TextToolbarStatus get() = platform.status

    override fun hide() = platform.hide()

    private fun copy(default: (() -> Unit)?): (() -> Unit)? = default?.let {
        {
            if (controller.copy()?.also(clipboard::setText) == null) it() else platform.hide()
        }
    }

    private fun cut(default: (() -> Unit)?): (() -> Unit)? = default?.let {
        {
            if (controller.cut()?.also(clipboard::setText) == null) it() else platform.hide()
        }
    }

    private fun paste(default: (() -> Unit)?): (() -> Unit)? = default?.let {
        {
            val text = clipboard.getText()
            if (text == null) it() else controller.paste(text)
            platform.hide()
        }
    }

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) = platform.showMenu(rect, copy(onCopyRequested), paste(onPasteRequested), cut(onCutRequested), onSelectAllRequested)

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
        onAutofillRequested: (() -> Unit)?,
    ) = platform.showMenu(rect, copy(onCopyRequested), paste(onPasteRequested), cut(onCutRequested), onSelectAllRequested, onAutofillRequested)
}

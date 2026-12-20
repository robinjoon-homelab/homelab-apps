package xyz.robinjoon.agentdocs.client.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.searchTitles
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.ControlShape
import xyz.robinjoon.agentdocs.client.ui.common.GroupShape
import xyz.robinjoon.agentdocs.client.ui.common.userMessage
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

private const val PALETTE_LIMIT = 20

/** Documents the palette lists: title matches only, one row per document, at most 20, like the web. */
fun paletteHits(results: List<ClientSummary>): List<ClientSummary> =
    results.filter { it.kind == "title" }.distinctBy { it.id }.take(PALETTE_LIMIT)

/**
 * Next highlighted row after an arrow key. With a query the row after the documents is "search body and
 * comments", so the highlight can move one past the last document.
 */
fun movePaletteSelection(current: Int, delta: Int, hits: Int, hasQuery: Boolean): Int {
    val last = if (hasQuery) hits else maxOf(hits - 1, 0)
    return (current + delta).coerceIn(0, last)
}

/**
 * Ctrl/Cmd+K title quick jump across every space, in the web's `.palette`: 600 wide at 12% from the top, a
 * borderless 16px input over `.menu-item` rows. Signed in it asks the server's title search, the web's
 * `/api/search/titles`, also with an empty query; the local sample lists recently viewed documents instead.
 * Enter on the last row opens full search for body and comment matches.
 */
@Composable
fun CommandPalette(state: AppState, onDismiss: () -> Unit) {
    val web = LocalWebColors.current
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<ClientSummary>>(emptyList()) }
    var selected by remember { mutableIntStateOf(0) }
    var failure by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState()
    val trimmed = query.trim()

    LaunchedEffect(query, state.session) {
        delay(120)
        try {
            hits = when {
                !state.isLocal -> state.store.searchTitles(query).distinctBy { it.id }.take(PALETTE_LIMIT)
                trimmed.isEmpty() -> state.store.recent().distinctBy { it.id }.take(PALETTE_LIMIT)
                else -> paletteHits(state.store.search(trimmed))
            }
            failure = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            hits = emptyList()
            failure = e.userMessage()
        }
        selected = 0
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(selected, hits) {
        val above = if (failure != null) 1 else 0
        if (selected in 0..hits.size) list.animateScrollToItem(selected + above)
    }

    fun go(route: Route) {
        onDismiss()
        state.navigate(route)
    }

    fun choose() {
        val hit = hits.getOrNull(selected)
        when {
            hit != null -> go(state.documentRoute(hit))
            trimmed.isNotEmpty() -> go(Route.Search(trimmed))
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color(0x590A0A0A))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.TopCenter,
        ) {
            val resultsMax = maxHeight * 0.5f
            Column(
                Modifier
                    .padding(top = maxHeight * 0.12f, start = 16.dp, end = 16.dp)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .shadow(24.dp, GroupShape, ambientColor = Color(0x1F141412), spotColor = Color(0x1F141412))
                    .clip(GroupShape)
                    .background(web.paper)
                    .border(1.dp, web.line, GroupShape)
                    // Clicks inside the palette must not reach the backdrop that closes it.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .semantics { contentDescription = "문서 바로 가기" },
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .drawBehind { drawLine(web.line, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx()) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    val style = TextStyle(fontSize = 16.sp, lineHeight = 27.2.sp, color = web.ink)
                    if (query.isEmpty()) Text("문서 제목으로 이동…", color = web.muted, style = style)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = style,
                        cursorBrush = SolidColor(web.ink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { choose() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionDown -> {
                                        selected = movePaletteSelection(selected, 1, hits.size, trimmed.isNotEmpty())
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        selected = movePaletteSelection(selected, -1, hits.size, trimmed.isNotEmpty())
                                        true
                                    }
                                    Key.Enter, Key.NumPadEnter -> {
                                        choose()
                                        true
                                    }
                                    Key.Escape -> {
                                        onDismiss()
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                }
                if (failure != null || hits.isNotEmpty() || trimmed.isNotEmpty()) {
                    LazyColumn(state = list, modifier = Modifier.heightIn(max = resultsMax).padding(4.dp)) {
                        failure?.let { message ->
                            item {
                                Text(
                                    "검색하지 못했습니다: $message",
                                    color = web.danger,
                                    style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                )
                            }
                        }
                        itemsIndexed(hits, key = { _, hit -> hit.id }) { index, hit ->
                            PaletteRow(selected = index == selected, onClick = { go(state.documentRoute(hit)) }) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        hit.title.ifBlank { hit.path },
                                        color = web.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(fontSize = 14.sp, lineHeight = 23.8.sp, fontWeight = FontWeight.W600),
                                    )
                                    Text(
                                        "${state.space(hit.space)?.name ?: hit.space} · ${hit.path}",
                                        color = web.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(fontSize = 13.sp, lineHeight = 22.1.sp),
                                    )
                                }
                            }
                        }
                        if (trimmed.isNotEmpty()) {
                            item(key = "full-search") {
                                PaletteRow(selected = selected == hits.size, onClick = { go(Route.Search(trimmed)) }) {
                                    Text(
                                        "본문·댓글에서 “$trimmed” 검색",
                                        color = web.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(fontSize = 14.sp, lineHeight = 23.8.sp),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text("전체 검색", color = web.muted, style = TextStyle(fontSize = 12.sp, lineHeight = 20.4.sp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The web's `.menu-item`: 6/10 padding, small radius, washed when hovered or selected. */
@Composable
private fun PaletteRow(selected: Boolean, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val web = LocalWebColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(ControlShape)
            .background(if (selected) web.wash else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

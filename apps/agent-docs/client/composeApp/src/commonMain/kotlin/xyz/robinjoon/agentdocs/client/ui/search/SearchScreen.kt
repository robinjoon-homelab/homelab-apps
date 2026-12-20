package xyz.robinjoon.agentdocs.client.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.MeasureDocument
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.BadgeTone
import xyz.robinjoon.agentdocs.client.ui.common.ControlShape
import xyz.robinjoon.agentdocs.client.ui.common.LoadingBox
import xyz.robinjoon.agentdocs.client.ui.common.MutedSmall
import xyz.robinjoon.agentdocs.client.ui.common.WebBadge
import xyz.robinjoon.agentdocs.client.ui.common.WebButton
import xyz.robinjoon.agentdocs.client.ui.common.WebEmptyState
import xyz.robinjoon.agentdocs.client.ui.common.WebList
import xyz.robinjoon.agentdocs.client.ui.common.WebListRow
import xyz.robinjoon.agentdocs.client.ui.common.WebPage
import xyz.robinjoon.agentdocs.client.ui.common.WebSegmented
import xyz.robinjoon.agentdocs.client.ui.common.userMessage
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

private sealed interface SearchResult {
    data object Idle : SearchResult
    data object Searching : SearchResult
    data class Hits(val query: String, val hits: List<ClientSummary>) : SearchResult
    data class Failed(val message: String) : SearchResult
}

/** The web's HIT_KIND_LABEL. */
fun hitKindLabel(kind: String) = when (kind) {
    "block" -> "본문"
    "comment" -> "댓글"
    else -> "제목"
}

/** The web's normalizeQuery: trimmed, inner whitespace collapsed. */
fun normalizeQuery(query: String): String = query.trim().replace(Regex("\\s+"), " ")

/** Where a hit opens: its thread, else its block, else the document, like the web's hitHref. */
fun hitRoute(state: AppState, hit: ClientSummary): Route = when {
    hit.threadId != null -> state.documentRoute(hit, hit.threadId)
    else -> state.documentRoute(hit, blockId = hit.blockId)
}

/**
 * S-07 in the web's narrow page: the query box, 이 스페이스 or 모든 스페이스 with a space picker, then the hits
 * in one bordered list. Query and scope go back into the route so going back returns to the same results.
 */
@Composable
fun SearchScreen(state: AppState, route: Route.Search) {
    val web = LocalWebColors.current
    var input by remember { mutableStateOf(route.query) }
    var space by remember { mutableStateOf(route.space) }
    var result by remember { mutableStateOf<SearchResult>(SearchResult.Idle) }
    var attempt by remember { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // "This space" is the one the user came from, not simply the first one in the list.
    val currentSpace = state.currentSpace ?: state.spaces.firstOrNull { !it.archived }?.slug
    LaunchedEffect(input, space, state.session, attempt) {
        val text = normalizeQuery(input)
        if (text.isEmpty()) {
            state.replace(Route.Search("", space))
            result = SearchResult.Idle
            return@LaunchedEffect
        }
        delay(300)
        state.replace(Route.Search(text, space))
        result = SearchResult.Searching
        result = try {
            SearchResult.Hits(text, state.store.search(text, space))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SearchResult.Failed(e.userMessage())
        }
    }
    WebPage("검색", maxWidth = MeasureDocument) {
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SearchField(input, { input = it }, Modifier.focusRequester(focus))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                WebSegmented(
                    listOf(true to "이 스페이스", false to "모든 스페이스"),
                    space != null,
                    { scoped -> space = if (scoped) space ?: currentSpace else null },
                )
                if (space != null) SpacePicker(state, space!!) { space = it }
            }
        }
        when (val current = result) {
            SearchResult.Idle -> Text(
                "검색어를 입력하세요. 문서 제목으로 바로 가려면 ⌘K를 누르세요.",
                color = web.muted,
                style = TextStyle(fontSize = 15.sp, lineHeight = 24.sp),
            )
            SearchResult.Searching -> LoadingBox()
            is SearchResult.Failed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(current.message, color = web.danger, style = TextStyle(fontSize = 14.sp), modifier = Modifier.weight(1f))
                WebButton("다시 시도", { attempt++ }, small = true)
            }
            is SearchResult.Hits -> if (current.hits.isEmpty()) {
                WebEmptyState("검색 결과가 없습니다", "다른 검색어를 쓰거나 범위를 모든 스페이스로 넓혀 보세요.")
            } else {
                MutedSmall("결과 ${current.hits.size}개", Modifier.padding(bottom = 13.dp))
                WebList {
                    current.hits.forEachIndexed { index, hit ->
                        HitRow(state, hit, current.query, last = index == current.hits.lastIndex)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit, modifier: Modifier) {
    val web = LocalWebColors.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, color = web.ink),
        cursorBrush = SolidColor(web.ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {}),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(ControlShape)
            .background(web.paper)
            .border(1.dp, web.edge, ControlShape)
            .semantics { contentDescription = "검색어" },
        decorationBox = { inner ->
            Row(
                Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Search, null, tint = web.muted, modifier = Modifier.size(16.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text("제목, 본문, 댓글 검색", color = web.muted, style = TextStyle(fontSize = 16.sp, lineHeight = 24.sp))
                    inner()
                }
            }
        },
    )
}

@Composable
private fun SpacePicker(state: AppState, selected: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        WebButton(state.space(selected)?.name ?: selected, { open = true }, icon = AppIcons.ExpandMore, label = "검색할 스페이스")
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.spaces.forEach { candidate ->
                DropdownMenuItem(text = { Text(candidate.name) }, onClick = {
                    open = false
                    onPick(candidate.slug)
                })
            }
        }
    }
}

/** The web's HitRow: kind badge, highlighted title, "space · path", then the snippet for body and comment hits. */
@Composable
private fun HitRow(state: AppState, hit: ClientSummary, query: String, last: Boolean) {
    val web = LocalWebColors.current
    WebListRow(last = last, onClick = { state.navigate(hitRoute(state, hit)) }) {
        WebBadge(hitKindLabel(hit.kind), if (hit.kind == "comment") BadgeTone.WARNING else BadgeTone.NEUTRAL)
        Column(Modifier.weight(1f)) {
            Text(
                marked(hit.title.ifBlank { hit.path }, query, web.mark),
                color = web.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 15.sp, lineHeight = 24.sp, fontWeight = FontWeight.W600),
            )
            Text(
                "${state.space(hit.space)?.name ?: hit.space} · ${hit.path}",
                color = web.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp),
            )
            if (hit.snippet.isNotBlank() && hit.kind != "title") {
                Text(
                    marked(hit.snippet, query, web.mark),
                    color = web.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp),
                )
            }
        }
    }
}

/** Marks each query term, case-insensitively, like the web's highlightSnippet. */
private fun marked(text: String, query: String, mark: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    query.split(' ').filter { it.isNotBlank() }.forEach { term ->
        var index = text.indexOf(term, ignoreCase = true)
        while (index >= 0) {
            addStyle(SpanStyle(background = mark), index, index + term.length)
            index = text.indexOf(term, index + term.length, ignoreCase = true)
        }
    }
}

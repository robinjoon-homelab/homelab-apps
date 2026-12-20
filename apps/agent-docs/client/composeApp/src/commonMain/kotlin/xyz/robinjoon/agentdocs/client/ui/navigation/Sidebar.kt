package xyz.robinjoon.agentdocs.client.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import xyz.robinjoon.agentdocs.client.ClientSpace
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.HistoryButtons
import xyz.robinjoon.agentdocs.client.ui.featureAllowed
import xyz.robinjoon.agentdocs.client.ui.FeatureKeys
import xyz.robinjoon.agentdocs.client.ui.NewDocumentRequest
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.ActorChip
import xyz.robinjoon.agentdocs.client.ui.common.ButtonKind
import xyz.robinjoon.agentdocs.client.ui.common.ConfirmDialog
import xyz.robinjoon.agentdocs.client.ui.common.WebButton
import xyz.robinjoon.agentdocs.client.ui.common.WebIconButton
import xyz.robinjoon.agentdocs.client.ui.common.userMessage
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/** A visible tree row: a node at its depth. */
private data class TreeRow(val node: PathNode, val depth: Int)

private fun visibleRows(nodes: List<PathNode>, expanded: Set<String>, depth: Int = 0): List<TreeRow> =
    nodes.flatMap { node ->
        listOf(TreeRow(node, depth)) +
            if (node.path in expanded) visibleRows(node.children, expanded, depth + 1) else emptyList()
    }

/** Where a dragged tree document may land: under another document, at the top ("") or in the trash. */
private sealed interface DropTarget {
    data class Under(val path: String) : DropTarget
    data object Trash : DropTarget
}

fun isWithinPath(path: String, ancestor: String): Boolean = path == ancestor || path.startsWith("$ancestor/")

/** The path a document gets when moved under [folder]; "" is the top of the space, like the web's movedPath. */
fun movedPath(path: String, folder: String): String {
    val name = path.substringAfterLast('/')
    return if (folder.isEmpty()) name else "$folder/$name"
}

fun descendantCount(documents: List<ClientSummary>, path: String): Int =
    documents.count { it.path != path && isWithinPath(it.path, path) }

/** Drag state shared by the tree rows; bounds are in window coordinates. */
private class TreeDrag {
    var source by mutableStateOf<ClientSummary?>(null)
    var target by mutableStateOf<DropTarget?>(null)
    val rows = mutableStateMapOf<String, Rect>()
    var trash by mutableStateOf<Rect?>(null)
    var root by mutableStateOf<Rect?>(null)

    fun accepts(target: DropTarget, source: ClientSummary): Boolean =
        target is DropTarget.Trash || (target is DropTarget.Under && !isWithinPath(target.path, source.path))

    fun locate(point: Offset): DropTarget? {
        val dragged = source ?: return null
        val found = when {
            trash?.contains(point) == true -> DropTarget.Trash
            else -> rows.entries.firstOrNull { it.value.contains(point) }?.let { DropTarget.Under(it.key) }
                ?: if (root?.contains(point) == true) DropTarget.Under("") else null
        }
        return found?.takeIf { accepts(it, dragged) }
    }
}

/**
 * The web sidebar: space switcher, theme and fold buttons on top; search, home and inbox, then the open space's
 * trash, document tree and library; settings links; the account at the bottom. The same content sits fixed at
 * 1024 and wider and in the drawer below. [history] adds the desktop's back and forward buttons above it, for the
 * fixed sidebar only, since the bar above the drawer already has them.
 */
@Composable
fun Sidebar(state: AppState, onNavigated: () -> Unit, onCollapse: () -> Unit, history: Boolean = false) {
    val web = LocalWebColors.current
    val space = state.space(state.sidebarSpace)
    LaunchedEffect(space?.slug, state.session) {
        space?.let { if (it.slug !in state.documents) state.refreshDocuments(it.slug) }
    }
    fun go(route: Route) {
        state.navigateTop(route)
        onNavigated()
    }
    val drag = remember(space?.slug) { TreeDrag() }
    var pendingTrash by remember(space?.slug) { mutableStateOf<ClientSummary?>(null) }
    val listed = space?.let { state.documents[it.slug] }.orEmpty()
    val rows = remember(space?.slug, state.documents[space?.slug], state.expanded[space?.slug]) {
        if (space == null) emptyList() else visibleRows(buildPathTree(listed), state.expanded[space.slug].orEmpty())
    }
    val route = state.route
    fun feature(key: String) = (route as? Route.Feature)?.key == key

    Column(
        Modifier
            .fillMaxHeight()
            .background(web.surface)
            .semantics { contentDescription = "사이드바" },
    ) {
        if (history && state.browserHistory) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { HistoryButtons(state, size = 28.dp) }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = if (history && state.browserHistory) 4.dp else 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpaceSwitcher(state, space, Modifier.weight(1f), onPick = { go(Route.Space(it.slug)) }, onNewSpace = {
                state.newSpaceRequested = true
                go(Route.Home)
            })
            ThemeToggle(state)
            WebIconButton(AppIcons.Sidebar, "사이드바 접기", onCollapse)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 16.dp),
        ) {
            item {
                NavItem(AppIcons.Search, "검색", active = false, trailing = { NavKbd("⌘K") }) {
                    onNavigated()
                    state.paletteOpen = true
                }
            }
            item { NavItem(AppIcons.Home, "홈", route == Route.Home) { go(Route.Home) } }
            item {
                NavItem(
                    AppIcons.Inbox,
                    "인박스",
                    route == Route.Inbox,
                    trailing = state.unread.takeIf { it > 0 }?.let { count -> { NavCount(count) } },
                ) { go(Route.Inbox) }
            }
            if (space != null) {
                if (space.canEdit) {
                    item {
                        NavItem(
                            AppIcons.Trash,
                            "휴지통",
                            (route as? Route.Trash)?.space == space.slug,
                            dropTarget = drag.source != null && drag.target == DropTarget.Trash,
                            modifier = Modifier.onGloballyPositioned { drag.trash = it.boundsInWindow() },
                        ) { go(Route.Trash(space.slug)) }
                    }
                }
                item {
                    NavSection("문서", onClick = { go(Route.Space(space.slug)) }) {
                        if (space.canEdit) {
                            WebIconButton(AppIcons.Add, "새 문서", {
                                state.newDocument = NewDocumentRequest(space.slug)
                                onNavigated()
                            }, size = 22.dp, iconSize = 14.dp)
                        }
                    }
                }
                state.documentErrors[space.slug]?.let { error ->
                    item {
                        Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(error, color = web.danger, style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp))
                            WebButton("다시 시도", { state.launch { state.refreshDocuments(space.slug) } }, small = true)
                        }
                    }
                }
                if (state.documents[space.slug] != null && listed.isEmpty()) {
                    item {
                        Text(
                            "문서가 없습니다.",
                            color = web.muted,
                            style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp),
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
                item {
                    // The space top is a drop target, like the web's .tree-root around the list.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(if (listed.isEmpty()) 0.dp else 4.dp)
                            .onGloballyPositioned { coordinates ->
                                val top = coordinates.positionInWindow()
                                drag.root = Rect(top.x, top.y - 2000f, top.x + coordinates.size.width, top.y + 100_000f)
                            },
                    )
                }
                items(rows, key = { "tree:" + it.node.path }) { row ->
                    TreeItem(
                        state = state,
                        space = space,
                        row = row,
                        drag = drag,
                        onOpen = { document ->
                            state.navigate(state.documentRoute(document))
                            onNavigated()
                        },
                        onAddChild = {
                            state.newDocument = NewDocumentRequest(space.slug, row.node.path)
                            onNavigated()
                        },
                        onDrop = { source, target ->
                            when (target) {
                                DropTarget.Trash ->
                                    if (descendantCount(listed, source.path) > 0) pendingTrash = source
                                    else trashFromTree(state, space.slug, source)
                                is DropTarget.Under -> moveInTree(state, space.slug, listed, source, target.path)
                            }
                        },
                    )
                }
                item { NavSection("라이브러리") }
                item {
                    NavItem(AppIcons.Document, "템플릿", feature(FeatureKeys.TEMPLATES)) {
                        go(Route.Feature(FeatureKeys.TEMPLATES, space.slug))
                    }
                }
                item {
                    NavItem(AppIcons.Settings, "라이프사이클", feature(FeatureKeys.LIFECYCLES) || feature(FeatureKeys.BOARD)) {
                        go(Route.Feature(FeatureKeys.LIFECYCLES, space.slug))
                    }
                }
            }
            item { NavSection("설정") }
            // Like the web sidebar: space settings, data and webhooks for the account owner; agent connections for
            // everyone signed in, who manage their own. The local sample has none of them.
            if (space != null && featureAllowed(state, FeatureKeys.SPACE_SETTINGS)) {
                item {
                    NavItem(AppIcons.Settings, "스페이스 설정", feature(FeatureKeys.SPACE_SETTINGS)) {
                        go(Route.Feature(FeatureKeys.SPACE_SETTINGS, space.slug))
                    }
                }
            }
            if (featureAllowed(state, FeatureKeys.AGENTS)) {
                item {
                    NavItem(AppIcons.Agent, "에이전트 연결", feature(FeatureKeys.AGENTS) || feature(FeatureKeys.AUTHORIZE)) {
                        go(Route.Feature(FeatureKeys.AGENTS))
                    }
                }
            }
            if (featureAllowed(state, FeatureKeys.DATA)) {
                item { NavItem(AppIcons.Folder, "데이터", feature(FeatureKeys.DATA)) { go(Route.Feature(FeatureKeys.DATA)) } }
            }
            if (featureAllowed(state, FeatureKeys.WEBHOOKS)) {
                item { NavItem(AppIcons.Link, "Webhook", feature(FeatureKeys.WEBHOOKS)) { go(Route.Feature(FeatureKeys.WEBHOOKS)) } }
            }
            // The web has no settings page; the app keeps server connection and theme choice here.
            item { NavItem(AppIcons.Account, "앱 설정", route == Route.Settings) { go(Route.Settings) } }
        }
        SidebarFooter(state, onNavigated)
    }
    pendingTrash?.let { document ->
        val count = descendantCount(listed, document.path)
        ConfirmDialog(
            title = "휴지통으로 이동",
            body = "이 문서와 하위 문서 ${count}개를 휴지통으로 옮깁니다. 스페이스의 휴지통에서 복원할 수 있습니다.",
            confirm = "휴지통으로 이동",
            onConfirm = {
                pendingTrash = null
                space?.let { trashFromTree(state, it.slug, document) }
            },
            onDismiss = { pendingTrash = null },
        )
    }
}

/** Saves the open document first when the moved one is it or under it, so its edits are not left behind. */
private suspend fun saveOpenUnder(state: AppState, path: String): Boolean {
    val open = state.openDocument ?: return true
    if (!isWithinPath(open.path, path)) return true
    return state.inputGuard?.save?.invoke() ?: true
}

private fun trashFromTree(state: AppState, space: String, document: ClientSummary) {
    state.launch {
        try {
            if (!saveOpenUnder(state, document.path)) {
                state.message("열린 문서를 저장하지 못해 휴지통으로 옮기지 않았습니다.")
                return@launch
            }
            val affectsOpen = state.openDocument?.let { isWithinPath(it.path, document.path) } == true
            state.store.trash(document.id)
            state.refreshDocuments(space)
            state.message("‘${document.title.ifBlank { document.path }}’ 문서를 휴지통으로 옮겼습니다")
            if (affectsOpen) state.navigateTop(Route.Space(space))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            state.message(e.userMessage())
        }
    }
}

private fun moveInTree(state: AppState, space: String, listed: List<ClientSummary>, document: ClientSummary, folder: String) {
    val path = movedPath(document.path, folder)
    if (path == document.path) return
    if (pathProblem(path) != null) {
        state.message(PATH_RULE_TEXT)
        return
    }
    val along = descendantCount(listed, document.path)
    val parent = listed.firstOrNull { it.path == folder }
    state.launch {
        try {
            if (!saveOpenUnder(state, document.path)) {
                state.message("열린 문서를 저장하지 못해 옮기지 않았습니다.")
                return@launch
            }
            val current = state.store.open(document.id)
            val moved = state.store.save(current.copy(summary = current.summary.copy(path = path)))
            val place = if (folder.isEmpty()) "최상위로" else "‘${parent?.title ?: folder}’ 아래로"
            val what = if (along > 0) "‘${moved.title}’와(과) 하위 문서 ${along}개를" else "‘${moved.title}’을(를)"
            state.message("$what $place 옮겼습니다")
            state.refreshDocuments(space)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            state.message(e.userMessage())
        }
    }
}

const val PATH_RULE_TEXT =
    "경로는 /로 나눈 이름 1~10개입니다. 이름은 글자, 숫자, . _ - 로 1~80자이고 전체 300자 이하입니다. 예: guides/setup"

@Composable
private fun ThemeToggle(state: AppState) {
    val dark = when (state.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    WebIconButton(
        if (dark) AppIcons.Sun else AppIcons.Moon,
        if (dark) "라이트 모드로 전환" else "다크 모드로 전환",
        { state.themeMode = if (dark) ThemeMode.LIGHT else ThemeMode.DARK },
        pressed = dark,
    )
}

/** Web's initial for the space icon: the first letter of the name. */
fun spaceInitial(name: String): String = name.trim().take(1).uppercase().ifEmpty { "A" }

@Composable
private fun SpaceSwitcher(
    state: AppState,
    current: ClientSpace?,
    modifier: Modifier,
    onPick: (ClientSpace) -> Unit,
    onNewSpace: () -> Unit,
) {
    val web = LocalWebColors.current
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (hovered) web.wash else Color.Transparent)
                .hoverable(interaction)
                .clickable(role = Role.Button, interactionSource = interaction, indication = null) { open = !open }
                .padding(vertical = 4.dp)
                .semantics { contentDescription = "스페이스 선택, 현재 ${current?.name ?: "Agent Docs"}" },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpaceIcon(current?.name?.let(::spaceInitial) ?: "A")
            Text(
                current?.name ?: "Agent Docs",
                color = web.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp, fontWeight = FontWeight.W600),
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(AppIcons.ExpandMore, contentDescription = null, tint = web.ink, modifier = Modifier.size(14.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.spacesError?.let { DropdownMenuItem(text = { Text(it) }, onClick = { open = false }, enabled = false) }
            val pickable = state.spaces.filter { !it.archived }
            pickable.forEach { space ->
                DropdownMenuItem(
                    text = { Text(space.name, style = TextStyle(fontSize = 14.sp)) },
                    leadingIcon = { SpaceIcon(spaceInitial(space.name)) },
                    trailingIcon = if (space.slug == current?.slug) ({ Icon(AppIcons.Check, "현재", Modifier.size(14.dp)) }) else null,
                    onClick = {
                        open = false
                        onPick(space)
                    },
                )
            }
            if (pickable.isNotEmpty() && state.owner && !state.isLocal) HorizontalDivider()
            if (state.owner && !state.isLocal) {
                DropdownMenuItem(
                    text = { Text("새 스페이스", style = TextStyle(fontSize = 14.sp)) },
                    leadingIcon = { Icon(AppIcons.Add, null, Modifier.size(14.dp)) },
                    onClick = {
                        open = false
                        onNewSpace()
                    },
                )
            }
        }
    }
}

@Composable
fun SpaceIcon(initial: String, size: Int = 22) {
    val web = LocalWebColors.current
    Box(
        Modifier.size(size.dp).background(web.wash, RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(initial, color = web.action, style = TextStyle(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.W700))
    }
}

/** The web's `.nav-item`: 36 high, muted until hovered, washed with a 3px action bar when active. */
@Composable
fun NavItem(
    icon: ImageVector?,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    dropTarget: Boolean = false,
    textStyle: TextStyle? = null,
    color: Color? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val web = LocalWebColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val content = when {
        active -> web.action
        hovered -> web.ink
        else -> color ?: web.muted
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active || hovered || dropTarget) web.wash else Color.Transparent)
            .then(if (dropTarget) Modifier.border(1.dp, web.edge, RoundedCornerShape(6.dp)) else Modifier)
            .drawBehind { if (active) drawRect(web.action, size = size.copy(width = 3.dp.toPx())) }
            .hoverable(interaction)
            .clickable(role = Role.Button, interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
        Text(
            label,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle ?: TextStyle(
                fontSize = 14.sp,
                lineHeight = 22.4.sp,
                fontWeight = if (active) FontWeight.W600 else FontWeight.W400,
            ),
            modifier = Modifier.weight(1f, fill = trailing != null),
        )
        trailing?.invoke(this)
    }
}

@Composable
private fun NavKbd(text: String) {
    Text(text, color = LocalWebColors.current.muted, style = TextStyle(fontSize = 11.sp, lineHeight = 16.sp))
}

@Composable
private fun NavCount(count: Int) {
    val web = LocalWebColors.current
    Text(
        if (count > 99) "99+" else count.toString(),
        color = web.paper,
        style = TextStyle(fontSize = 11.sp, lineHeight = 18.sp, fontWeight = FontWeight.W700),
        modifier = Modifier
            .background(web.ink, CircleShape)
            .padding(horizontal = 6.dp)
            .semantics { contentDescription = "읽지 않은 알림 ${count}개" },
    )
}

/** The web's `.nav-section`: 12 bold label, 20 above and 4 below. */
@Composable
private fun NavSection(text: String, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val web = LocalWebColors.current
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp).padding(horizontal = 8.dp).heightIn(min = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = web.muted,
            style = TextStyle(fontSize = 12.sp, lineHeight = 19.2.sp, fontWeight = FontWeight.W700),
            modifier = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier,
        )
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun TreeItem(
    state: AppState,
    space: ClientSpace,
    row: TreeRow,
    drag: TreeDrag,
    onOpen: (ClientSummary) -> Unit,
    onAddChild: () -> Unit,
    onDrop: (ClientSummary, DropTarget) -> Unit,
) {
    val web = LocalWebColors.current
    val node = row.node
    val document = node.document
    val hasChildren = node.children.isNotEmpty()
    val expanded = node.path in state.expanded[space.slug].orEmpty()
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val dropHere = drag.source != null && drag.target == DropTarget.Under(node.path)
    val toggle = { state.toggleExpanded(space.slug, node.path) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = (row.depth * 12).dp)
            .hoverable(interaction)
            .onGloballyPositioned {
                origin = it.positionInWindow()
                drag.rows[node.path] = it.boundsInWindow()
            }
            .semantics { if (hasChildren) stateDescription = if (expanded) "펼침" else "접힘" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (document == null) {
            // A folder left from before parents were documents.
            NavItem(
                null,
                node.label,
                active = false,
                dropTarget = dropHere,
                textStyle = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp),
                onClick = toggle,
                trailing = null,
                modifier = Modifier,
            )
            return@Row
        }
        if (hasChildren) {
            Box(
                Modifier
                    .size(width = 20.dp, height = 30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = toggle)
                    .semantics { contentDescription = "${node.label} ${if (expanded) "접기" else "펼치기"}" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (expanded) AppIcons.ExpandMore else AppIcons.ChevronRight, null, tint = web.muted, modifier = Modifier.size(14.dp))
            }
        }
        val dragModifier = if (!space.canEdit) Modifier else Modifier.pointerInput(document.id, state.touchInput) {
            val start: (Offset) -> Unit = { offset ->
                drag.source = document
                pointer = origin + offset
            }
            val move: (Offset) -> Unit = { delta ->
                pointer += delta
                drag.target = drag.locate(pointer)
            }
            val end: () -> Unit = {
                val source = drag.source
                val target = drag.target
                drag.source = null
                drag.target = null
                if (source != null && target != null) onDrop(source, target)
            }
            val cancel: () -> Unit = {
                drag.source = null
                drag.target = null
            }
            if (state.touchInput == true) {
                detectDragGesturesAfterLongPress(onDragStart = start, onDragEnd = end, onDragCancel = cancel) { change, delta ->
                    change.consume()
                    move(delta)
                }
            } else {
                detectDragGestures(onDragStart = start, onDragEnd = end, onDragCancel = cancel) { change, delta ->
                    change.consume()
                    move(delta)
                }
            }
        }
        NavItem(
            AppIcons.Document,
            node.label,
            active = document.id == state.openDocument?.id ||
                (state.route as? Route.Feature)?.let { it.key == FeatureKeys.FLOW && it.id == document.id } == true,
            dropTarget = dropHere,
            color = if (document.type == "flow") web.action else null,
            modifier = Modifier.weight(1f).then(dragModifier).alpha(if (drag.source?.id == document.id) 0.5f else 1f),
            onClick = { onOpen(document) },
        )
        if (space.canEdit) {
            // Shown on hover like the web; always there on touch, where hover does not exist.
            Box(Modifier.alpha(if (hovered || state.touchInput == true) 1f else 0f)) {
                WebIconButton(AppIcons.Add, "${node.label} 아래에 새 문서", onAddChild, size = 22.dp, iconSize = 14.dp)
            }
        }
    }
}

@Composable
private fun SidebarFooter(state: AppState, onNavigated: () -> Unit) {
    val web = LocalWebColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawLine(web.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val login = state.login
        if (login == null) {
            Text(
                "로컬 샘플 · 이 기기에만 저장",
                color = web.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp),
                modifier = Modifier.weight(1f),
            )
            WebButton("로그인", {
                state.navigateTop(Route.Login)
                onNavigated()
            }, kind = ButtonKind.GHOST, small = true)
        } else {
            ActorChip(login, Modifier.weight(1f))
            WebButton("로그아웃", { state.launch { state.logout() } }, kind = ButtonKind.GHOST, small = true)
        }
    }
}

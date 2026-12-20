package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarData
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerInputScope
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import xyz.robinjoon.agentdocs.client.ui.common.AVATAR_RETRY_MILLIS
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.robinjoon.agentdocs.client.activityAvatar
import xyz.robinjoon.agentdocs.client.editor.media.decodeMedia
import xyz.robinjoon.agentdocs.client.ui.common.AvatarSource
import xyz.robinjoon.agentdocs.client.ui.common.LocalAvatarSource
import xyz.robinjoon.agentdocs.client.ui.common.MutedSmall
import xyz.robinjoon.agentdocs.client.ui.document.LocalCommentDrafts
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import xyz.robinjoon.agentdocs.client.ui.common.PageMaxWidth
import xyz.robinjoon.agentdocs.client.ui.common.WebButton
import xyz.robinjoon.agentdocs.client.ui.common.WebIconButton
import xyz.robinjoon.agentdocs.client.ui.common.WebPage
import xyz.robinjoon.agentdocs.client.ui.features.AdminScreen
import xyz.robinjoon.agentdocs.client.ui.features.DataScreen
import xyz.robinjoon.agentdocs.client.ui.features.FlowScreen
import xyz.robinjoon.agentdocs.client.ui.features.LibraryNewDocument
import xyz.robinjoon.agentdocs.client.ui.features.LibraryScreen
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import xyz.robinjoon.agentdocs.client.ui.search.CommandPalette
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.ui.document.DocumentScreen
import xyz.robinjoon.agentdocs.client.ui.history.HistoryScreen
import xyz.robinjoon.agentdocs.client.ui.home.HomeScreen
import xyz.robinjoon.agentdocs.client.ui.home.SettingsScreen
import xyz.robinjoon.agentdocs.client.ui.inbox.InboxScreen
import xyz.robinjoon.agentdocs.client.ui.login.LoginScreen
import xyz.robinjoon.agentdocs.client.ui.login.SessionCheckScreen
import xyz.robinjoon.agentdocs.client.ui.login.SessionCheckStatus
import xyz.robinjoon.agentdocs.client.ui.navigation.Sidebar
import xyz.robinjoon.agentdocs.client.ui.search.SearchScreen
import xyz.robinjoon.agentdocs.client.ui.space.NewDocumentDialog
import xyz.robinjoon.agentdocs.client.ui.space.SpaceScreen
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import xyz.robinjoon.agentdocs.client.ui.trash.TrashScreen

/** Width classes following the web breakpoints: navigation moves into a drawer below 1024. */
enum class WidthClass { COMPACT, MEDIUM, EXPANDED }

@Immutable
data class ShellInfo(
    val width: WidthClass,
    /** 1280 and wider: comments sit beside the document instead of a sheet. */
    val sideNotes: Boolean,
    val maxWidth: Dp,
    val openDrawer: () -> Unit,
    /** The top bar is on screen (below 1024 or with the sidebar folded), so screens add no menu button. */
    val bar: Boolean = false,
) {
    val drawer: Boolean get() = width != WidthClass.EXPANDED
}

val LocalShell = staticCompositionLocalOf { ShellInfo(WidthClass.COMPACT, false, 400.dp, {}) }

/** Reading width of documents and lists, the web's --hl-measure-document. */
val MeasureDocument = 760.dp

@Composable
fun AppRoot(state: AppState) {
    LaunchedEffect(state) { state.sessionCheck.start() }
    // One loader per account: chips ask it instead of the network, and a login switch starts it over.
    val avatars = remember(state, state.session, state.avatarsEnabled) {
        if (state.avatarsEnabled) sessionAvatars(state) else null
    }
    CompositionLocalProvider(LocalAvatarSource provides avatars, LocalCommentDrafts provides state.commentDrafts) {
        AppScreens(state)
    }
    CloseDialogs(state)
}

@Composable
private fun AppScreens(state: AppState) {
    when {
        // Nothing of the local sample or an earlier account shows until the saved login has been checked.
        state.sessionCheck.status !is SessionCheckStatus.Ready -> SessionCheckScreen(state.sessionCheck)
        // The store holds back document calls until the user logs in again or logs out.
        state.sessionLost -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val alone = ShellInfo(WidthClass.EXPANDED, sideNotes = false, maxWidth = maxWidth, openDrawer = {})
            CompositionLocalProvider(LocalShell provides alone) { LoginScreen(state) }
            SnackbarHost(
                state.snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).widthIn(max = 560.dp),
            )
        }
        // The web serves /login and /oauth/authorize outside its app shell: no sidebar and no top bar.
        standalone(state.route) -> Standalone(state)
        else -> Shell(state)
    }
}

/**
 * People's GitHub pictures for the account on screen, through the same session-bound loader the space pages use.
 * The store already refuses a picture once the account or server changed.
 */
private fun sessionAvatars(state: AppState) = SessionAvatars(state.scope) { login ->
    if (state.isLocal) null
    else state.store.activityAvatar(login)?.let { withContext(Dispatchers.Default) { decodeMedia(it) } }
}

/**
 * Asks [load] once per login, so chips that recompose or scroll back never call again; a new account gets a new
 * one. A miss or failure is asked again only once [retryAfter] has passed since, so a passing network error
 * heals without a burst of calls. Logins differing only in case share the answer, as on GitHub.
 */
internal class SessionAvatars(
    private val scope: CoroutineScope,
    private val retryAfter: Duration = AVATAR_RETRY_MILLIS.milliseconds,
    private val time: TimeSource = TimeSource.Monotonic,
    private val load: suspend (String) -> ImageBitmap?,
) : AvatarSource {
    private class Answer(val picture: Deferred<ImageBitmap?>, val asked: TimeMark)

    private val lock = Mutex()
    private val known = HashMap<String, Answer>()

    override suspend fun avatar(login: String): ImageBitmap? {
        val answer = lock.withLock {
            val key = login.lowercase()
            known[key]?.takeUnless { stale(it) } ?: Answer(scope.async { fetch(login) }, time.markNow()).also { known[key] = it }
        }
        return answer.picture.await()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun stale(answer: Answer): Boolean =
        answer.picture.isCompleted && !answer.picture.isCancelled && answer.picture.getCompleted() == null &&
            answer.asked.elapsedNow() >= retryAfter

    private suspend fun fetch(login: String): ImageBitmap? =
        try {
            load(login)
        } catch (error: Exception) {
            // Only this loader's own cancellation stops it; a refused or broken picture shows the initial.
            if (error is CancellationException) currentCoroutineContext().ensureActive()
            null
        }
}

private fun standalone(route: Route): Boolean =
    route == Route.Login || (route as? Route.Feature)?.key == FeatureKeys.AUTHORIZE

@Composable
private fun Standalone(state: AppState) {
    LaunchedEffect(state.session) { state.refreshSpaces() }
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(state = backState, isBackEnabled = state.canGoBack, onBackCompleted = state::back)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .historyButtons(state)
            .shellKeys(state),
    ) {
        val width = when {
            maxWidth < 600.dp -> WidthClass.COMPACT
            maxWidth < 1024.dp -> WidthClass.MEDIUM
            else -> WidthClass.EXPANDED
        }
        val alone = ShellInfo(width, sideNotes = false, maxWidth = maxWidth, openDrawer = {})
        Surface(color = LocalWebColors.current.paper, contentColor = LocalWebColors.current.ink, modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalShell provides alone) {
                when (val route = state.route) {
                    Route.Login -> LoginScreen(state)
                    is Route.Feature -> if (featureAllowed(state, route.key)) AdminScreen(state, route) else NotFoundPage(state)
                    else -> Unit
                }
            }
        }
        SnackbarHost(
            state.snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).widthIn(max = 560.dp),
        ) { data -> WebToast(data) }
    }
}

@Composable
private fun Shell(state: AppState) {
    LaunchedEffect(state.session) {
        state.refreshSpaces()
        state.refreshUnread()
    }
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(state = backState, isBackEnabled = state.canGoBack, onBackCompleted = state::back)
    val web = LocalWebColors.current
    val pages = visitPages(state)

    Surface(
        color = web.paper,
        contentColor = web.ink,
        modifier = Modifier
            .fillMaxSize()
            .trackPointerKind(state)
            .historyButtons(state)
            .shellKeys(state),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = when {
                maxWidth < 600.dp -> WidthClass.COMPACT
                maxWidth < 1024.dp -> WidthClass.MEDIUM
                else -> WidthClass.EXPANDED
            }
            val narrow = width != WidthClass.EXPANDED
            val drawerState = rememberDrawerState(DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            val folded = !narrow && state.sidebarCollapsed
            val shell = ShellInfo(
                width = width,
                sideNotes = maxWidth >= 1280.dp,
                maxWidth = maxWidth,
                openDrawer = { if (narrow) scope.launch { drawerState.open() } else state.sidebarCollapsed = false },
                bar = narrow || folded,
            )
            CompositionLocalProvider(LocalShell provides shell) {
                if (!narrow) {
                    Row(Modifier.fillMaxSize()) {
                        if (!folded) {
                            Box(Modifier.width(state.sidebarWidth).fillMaxHeight()) {
                                Sidebar(state, onNavigated = {}, onCollapse = { state.sidebarCollapsed = true }, history = true)
                            }
                            SidebarEdge(state)
                        }
                        // The folded bar sits in the page like the web's and scrolls away; the content keeps its
                        // place in the tree, so folding the sidebar does not reload the open screen.
                        ScrollAwayBar(
                            scrollAway = folded,
                            resetKey = state.route,
                            bar = { if (folded) MobileBar(state, shell) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) { RouteContent(state, pages) }
                    }
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        drawerContent = {
                            ModalDrawerSheet(
                                Modifier.width(minOf(SIDEBAR_DRAWER_WIDTH, maxWidth * 0.9f)),
                                drawerContainerColor = web.surface,
                                drawerShape = RectangleShape,
                            ) {
                                Sidebar(
                                    state,
                                    onNavigated = { scope.launch { drawerState.close() } },
                                    onCollapse = { scope.launch { drawerState.close() } },
                                )
                            }
                        },
                    ) {
                        Column(Modifier.fillMaxSize().background(web.paper)) {
                            MobileBar(state, shell)
                            Box(Modifier.weight(1f).fillMaxWidth()) { RouteContent(state, pages) }
                        }
                    }
                }
                SnackbarHost(
                    state.snackbar,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).widthIn(max = 560.dp),
                ) { data -> WebToast(data) }
            }
        }
    }
    state.newDocument?.let { request ->
        // The server's dialog offers templates and lifecycles, so the library owner draws it; local keeps the simple one.
        if (state.isLocal) NewDocumentDialog(state, request, onDismiss = { state.newDocument = null })
        else LibraryNewDocument(state, request)
    }
    if (state.paletteOpen) CommandPalette(state, onDismiss = { state.paletteOpen = false })
}

/** The web drawer is min(--sidebar-width, 90vw) wide. */
private val SIDEBAR_DRAWER_WIDTH = 260.dp

/**
 * App-wide keys: Cmd+K opens the palette like the web; Cmd+[ and Cmd+] go back and forward like a Mac browser,
 * also from inside the editor, which uses Tab and Shift+Tab for indenting. Cmd+\\ folds the sidebar. A dialog,
 * menu or the palette has the keys to itself while it is open, so none of these reach the screen behind it.
 */
private fun shellShortcut(state: AppState, event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown || !(event.isMetaPressed || event.isCtrlPressed)) return false
    return when (event.key) {
        Key.K -> {
            state.paletteOpen = true
            true
        }
        Key.LeftBracket -> !event.isShiftPressed && !event.isAltPressed && state.historyBack()
        Key.RightBracket -> !event.isShiftPressed && !event.isAltPressed && state.historyForward()
        Key.Backslash -> {
            state.sidebarCollapsed = !state.sidebarCollapsed
            true
        }
        else -> false
    }
}

/**
 * Cmd+Left and Cmd+Right go back and forward like a Mac browser. They run only after the focused field passed on
 * the key, so in text and the editor they still move the cursor to the line start or end.
 */
private fun historyKey(state: AppState, event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (!event.isMetaPressed || event.isCtrlPressed || event.isAltPressed || event.isShiftPressed) return false
    return when (event.key) {
        Key.DirectionLeft -> state.historyBack()
        Key.DirectionRight -> state.historyForward()
        else -> false
    }
}

/**
 * The shell's keys, [shellShortcut] before the focused element and [historyKey] after it. Keys reach only the
 * focused element and its parents, so on the desktop the shell itself holds focus whenever nothing inside does,
 * at start or after the focused field left the screen; otherwise Cmd+[ would do nothing until something was
 * clicked into. Dialogs and menus have their own focus, which this never takes from them.
 */
@Composable
private fun Modifier.shellKeys(state: AppState): Modifier {
    val keys = onPreviewKeyEvent { event -> shellShortcut(state, event) }.onKeyEvent { event -> historyKey(state, event) }
    if (!state.browserHistory) return keys
    val focus = remember { FocusRequester() }
    var adrift by remember { mutableStateOf(true) }
    LaunchedEffect(adrift) {
        // Read again when it runs: a screen that moved focus between two of its own fields already has it back.
        if (adrift) focus.requestFocus()
    }
    return keys.focusRequester(focus).onFocusChanged { adrift = !it.hasFocus }.focusTarget()
}

/**
 * A mouse's back and forward side buttons, on the desktop only: Android turns them into system back itself.
 * Seen first in the main layer, so an open dialog or menu, which sits in its own layer, keeps them away from the
 * screen behind it. Only the press counts, once per click.
 */
private fun Modifier.historyButtons(state: AppState): Modifier =
    if (!state.browserHistory) this
    else pointerInput(state) {
        awaitPointerEventScope {
            var back = false
            var forward = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val backPressed = event.buttons.isBackPressed && !back
                val forwardPressed = event.buttons.isForwardPressed && !forward
                back = event.buttons.isBackPressed
                forward = event.buttons.isForwardPressed
                if (event.type != PointerEventType.Press) continue
                val moved = when {
                    backPressed -> state.historyBack()
                    forwardPressed -> state.historyForward()
                    else -> false
                }
                if (moved) event.changes.forEach { it.consume() }
            }
        }
    }

/**
 * Keeps each visit's remembered screen state, such as list scroll and filters, while it can still be reached
 * with back or forward, so returning finds the screen where it was left. Desktop only, so Android keeps its
 * screens as before; state of visits that dropped out of the history is let go.
 */
@Composable
private fun visitPages(state: AppState): SaveableStateHolder? {
    if (!state.browserHistory) return null
    val pages = rememberSaveableStateHolder()
    val shown = remember(pages) { mutableSetOf<Long>() }
    val live = state.visitKeys
    DisposableEffect(live) {
        val gone = shown.filter { it !in live }
        gone.forEach(pages::removeState)
        shown.removeAll(gone.toSet())
        onDispose {}
    }
    shown += state.visitKey
    return pages
}

/**
 * Back and forward like a Mac browser's toolbar: disabled at either end, with the shortcut in the tooltip. Shown
 * only where the app keeps browser history, so Android's layout is unchanged.
 */
@Composable
internal fun HistoryButtons(state: AppState, size: Dp = 32.dp) {
    if (!state.browserHistory) return
    HistoryButton(AppIcons.HistoryBack, "뒤로", "뒤로 (⌘[)", state.canGoBack, size) { state.historyBack() }
    HistoryButton(AppIcons.HistoryForward, "앞으로", "앞으로 (⌘])", state.canGoForward, size) { state.historyForward() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryButton(icon: ImageVector, label: String, tip: String, enabled: Boolean, size: Dp, onClick: () -> Unit) {
    val web = LocalWebColors.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(tip) } },
        state = rememberTooltipState(),
    ) {
        WebIconButton(
            icon,
            label,
            onClick,
            enabled = enabled,
            size = size,
            tint = if (enabled) null else web.muted.copy(alpha = 0.4f),
        )
    }
}

/**
 * [bar] above [content]. With [scrollAway] the bar moves up with the content when it scrolls down and comes
 * back only once the content is at its top again, like the web's folded-sidebar bar in the page flow. Without
 * it the bar stays. [resetKey] shows the bar again, for example on a new screen.
 */
@Composable
internal fun ScrollAwayBar(
    scrollAway: Boolean,
    resetKey: Any?,
    bar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scroll = remember { BarScroll() }
    scroll.enabled = scrollAway
    LaunchedEffect(resetKey, scrollAway) { scroll.offset = 0f }
    // Each pointer event first counts as the page's; a side panel marked with LocalKeepTopBar then claims it.
    val keep = remember(scroll) { Modifier.pointerInput(scroll) { watchPointer { scroll.paused = true } } }
    Layout(
        content = {
            Box { bar() }
            Box { CompositionLocalProvider(LocalKeepTopBar provides keep) { content() } }
        },
        modifier = modifier
            .clipToBounds()
            .nestedScroll(scroll)
            .pointerInput(scroll) { watchPointer { scroll.paused = false } },
    ) { measurables, constraints ->
        val barPlaceable = measurables[0].measure(constraints.copy(minHeight = 0))
        scroll.height = barPlaceable.height.toFloat()
        val shown = (barPlaceable.height + scroll.offset.roundToInt()).coerceIn(0, barPlaceable.height)
        val width = constraints.maxWidth
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else barPlaceable.height
        val contentPlaceable = measurables[1].measure(Constraints.fixed(width, (height - shown).coerceAtLeast(0)))
        layout(width, height) {
            contentPlaceable.place(0, shown)
            barPlaceable.place(0, shown - barPlaceable.height)
        }
    }
}

/**
 * Put on a side panel inside [ScrollAwayBar] content, such as the comment rail: its own scrolling leaves the
 * folded bar alone, as on the web where only the page scroll moves it. Nothing outside a scroll-away bar.
 */
val LocalKeepTopBar = staticCompositionLocalOf<Modifier> { Modifier }

/** Runs [onEvent] for every pointer event in the initial pass, before anything inside handles it. */
private suspend fun PointerInputScope.watchPointer(onEvent: () -> Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            onEvent()
        }
    }
}

/** How far the bar has moved up, 0 to its height, driven by the content's scrolling. */
private class BarScroll : NestedScrollConnection {
    var enabled = true
    var height = 0f
    var offset by mutableFloatStateOf(0f)

    /** The last pointer was over a side panel, so the scroll is the panel's own. */
    var paused = false

    // Scrolling down hides the bar before the content moves, as if both were one page.
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (enabled && !paused && available.y < 0f) move(available.y) else Offset.Zero

    // Scrolling up shows it only with what the content could not use, so at the top.
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (enabled && !paused && available.y > 0f) move(available.y) else Offset.Zero

    private fun move(dy: Float): Offset {
        val before = offset
        offset = (before + dy).coerceIn(-height, 0f)
        return Offset(0f, offset - before)
    }
}

/** One-pixel border on the sidebar's right that can be dragged to change its width. */
@Composable
private fun SidebarEdge(state: AppState) {
    val web = LocalWebColors.current
    val density = LocalDensity.current
    Box(
        Modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(web.line),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .requiredWidth(7.dp)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        val next = state.sidebarWidth + with(density) { delta.toDp() }
                        state.sidebarWidth = next.coerceIn(SIDEBAR_MIN_WIDTH, SIDEBAR_MAX_WIDTH)
                    },
                )
                .semantics { contentDescription = "사이드바 너비 조절" },
        )
    }
}

private val SIDEBAR_MIN_WIDTH = 180.dp
private val SIDEBAR_MAX_WIDTH = 400.dp

/**
 * The web's .mobile-bar: shown below 1024 and when the sidebar is folded. Menu, brand, search and theme; on the
 * desktop also back and forward, which the browser gives the web.
 */
@Composable
private fun MobileBar(state: AppState, shell: ShellInfo) {
    val web = LocalWebColors.current
    val touch = shell.width == WidthClass.COMPACT || state.touchInput == true
    val button = if (touch) 44.dp else 32.dp
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(web.paper)
            .drawBehind { drawLine(web.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Android has no history buttons, like the web on a phone: system back covers it.
        WebIconButton(AppIcons.Menu, "사이드바 열기", shell.openDrawer, size = button)
        HistoryButtons(state, size = button)
        Text(
            "Agent Docs",
            color = web.ink,
            style = TextStyle(fontSize = 15.sp, lineHeight = 24.sp, fontWeight = FontWeight.W700),
            modifier = Modifier.weight(1f),
        )
        WebIconButton(AppIcons.Search, "검색", { state.paletteOpen = true }, size = button)
        val dark = when (state.themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        WebIconButton(
            if (dark) AppIcons.Sun else AppIcons.Moon,
            if (dark) "라이트 모드로 전환" else "다크 모드로 전환",
            { state.themeMode = if (dark) ThemeMode.LIGHT else ThemeMode.DARK },
            size = button,
            pressed = dark,
        )
    }
}

/** The web's toast: ink background, paper text, 14px, an optional action. */
@Composable
private fun WebToast(data: SnackbarData) {
    val web = LocalWebColors.current
    Row(
        Modifier
            .background(web.ink, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            data.visuals.message,
            color = web.paper,
            style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
            modifier = Modifier.weight(1f, fill = false),
        )
        data.visuals.actionLabel?.let { label ->
            Text(
                label,
                color = web.paper,
                style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.W600),
                modifier = Modifier.clickable(role = Role.Button) { data.performAction() },
            )
        }
    }
}

/**
 * While a window close waits for the save, and when a failed save held it back. The input stays on screen
 * until the user retries, copies it or chooses to discard it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CloseDialogs(state: AppState) {
    val lifecycle = state.lifecycle
    if (lifecycle.unsentHeld) {
        val drafts = state.commentDrafts
        @Suppress("DEPRECATION") // LocalClipboardManager is the only plain-text clipboard in common code.
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = lifecycle::cancelClose,
            title = { Text("보내지 않은 댓글이 있습니다") },
            text = {
                Text("작성 중인 댓글 ${drafts.count}개를 아직 보내지 않았습니다. 창을 닫으면 사라지니 필요한 입력은 복사해 두세요.")
            },
            confirmButton = { TextButton(onClick = lifecycle::cancelClose) { Text("계속 쓰기") } },
            dismissButton = {
                FlowRow(horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { clipboard.setText(AnnotatedString(drafts.bodies.joinToString("\n\n"))) }) {
                        Text("댓글 복사")
                    }
                    TextButton(onClick = lifecycle::closeDespiteUnsent) {
                        Text("보내지 않고 닫기", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
        )
    }
    if (lifecycle.closing) {
        // A quick save closes the window before this appears.
        var visible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(400)
            visible = true
        }
        if (visible) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("저장하고 닫는 중") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("마지막 입력을 저장하고 있습니다. 저장이 끝나면 창을 닫습니다.")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                },
                confirmButton = { TextButton(onClick = lifecycle::cancelClose) { Text("닫기 취소") } },
            )
        }
    }
    if (lifecycle.held) {
        val guard = state.inputGuard
        AlertDialog(
            onDismissRequest = lifecycle::cancelClose,
            title = { Text("저장하지 못해 창을 닫지 않았습니다") },
            text = {
                Text(
                    "${guard?.problem?.invoke() ?: "저장을 확인하지 못했습니다."} 입력은 이 화면에 그대로 있습니다. " +
                        "연결을 확인하고 다시 시도하거나, 입력을 복사해 둔 뒤 닫을 수 있습니다.",
                )
            },
            confirmButton = { TextButton(onClick = lifecycle::retryClose) { Text("다시 저장하고 닫기") } },
            dismissButton = {
                FlowRow(horizontalArrangement = Arrangement.End) {
                    if (guard != null) TextButton(onClick = guard.copy) { Text("입력 복사") }
                    TextButton(onClick = lifecycle::cancelClose) { Text("계속 편집") }
                    TextButton(onClick = lifecycle::closeWithoutSaving) {
                        Text("저장하지 않고 닫기", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
        )
    }
}

@Composable
private fun RouteContent(state: AppState, pages: SaveableStateHolder?) {
    if (pages == null) RouteScreen(state) else pages.SaveableStateProvider(state.visitKey) { RouteScreen(state) }
}

@Composable
private fun RouteScreen(state: AppState) {
    when (val route = state.route) {
        Route.Home -> HomeScreen(state)
        Route.Login -> LoginScreen(state)
        Route.Inbox -> InboxScreen(state)
        Route.Settings -> SettingsScreen(state)
        is Route.Space -> key(route.slug) { SpaceScreen(state, route.slug) }
        is Route.Document -> key(route.id) { DocumentScreen(state, route) }
        is Route.History -> key(route.documentId) { HistoryScreen(state, route.documentId) }
        // A new search visit starts a fresh screen; typing replaces the route in place and keeps this one.
        is Route.Search -> key(state.visitKey) { SearchScreen(state, route) }
        is Route.Trash -> key(route.space) { TrashScreen(state, route.space) }
        is Route.Feature -> key(route) { FeatureContent(state, route) }
    }
}

/**
 * Feature screens owned by the library, admin, data and flow owners; the shell only routes to them, after the
 * web's route guards. The guard reads the account on screen each time, so a link, the history or an account
 * switch never shows an owner page to someone else.
 */
@Composable
private fun FeatureContent(state: AppState, route: Route.Feature) {
    if (!featureAllowed(state, route.key)) {
        NotFoundPage(state)
        return
    }
    when (route.key) {
        FeatureKeys.TEMPLATES, FeatureKeys.LIFECYCLES, FeatureKeys.BOARD -> LibraryScreen(state, route)
        FeatureKeys.SPACE_SETTINGS, FeatureKeys.AGENTS, FeatureKeys.AUTHORIZE, FeatureKeys.WEBHOOKS -> AdminScreen(state, route)
        FeatureKeys.DATA -> DataScreen(state, route)
        FeatureKeys.FLOW, FeatureKeys.DESIGN -> FlowScreen(state, route)
        else -> WebPage("페이지를 찾을 수 없습니다") {
            MutedSmall("이 앱에서 열 수 없는 주소입니다.")
        }
    }
}

/** The web's NotFound, also for a page the account may not open, so it does not tell what is there. */
@Composable
internal fun NotFoundPage(state: AppState) {
    val web = LocalWebColors.current
    Column(
        Modifier.fillMaxSize().padding(24.dp).semantics { contentDescription = "찾을 수 없음" },
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("찾을 수 없습니다", color = web.ink, style = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.W700))
        Text("주소가 잘못되었거나 접근할 수 없는 페이지입니다.", color = web.muted, style = TextStyle(fontSize = 15.sp, lineHeight = 24.sp))
        WebButton("홈으로", { state.navigateTop(Route.Home) })
    }
}

/** Remembers whether the last press was a finger or a mouse; a pen keeps the earlier answer, like the web. */
private fun Modifier.trackPointerKind(state: AppState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type != PointerEventType.Press) continue
            when (event.changes.firstOrNull()?.type) {
                PointerType.Touch -> state.touchInput = true
                PointerType.Mouse -> state.touchInput = false
                else -> Unit
            }
        }
    }
}

/**
 * Common screen frame in the web's page style: no app bar, a 30px page title with the screen's actions on the
 * right, inside the 1040 page column. The content gets the rest of the height and pads itself.
 */
@Composable
fun ScreenScaffold(
    state: AppState,
    title: String,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val web = LocalWebColors.current
    val shell = LocalShell.current
    val compact = shell.width != WidthClass.EXPANDED
    Box(Modifier.fillMaxSize().background(web.paper)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Row(
                    Modifier
                        .widthIn(max = PageMaxWidth)
                        .fillMaxWidth()
                        .padding(
                            start = if (compact) 16.dp else 32.dp,
                            end = if (compact) 16.dp else 32.dp,
                            top = if (compact) 20.dp else 32.dp,
                            bottom = 24.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            color = web.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontSize = if (compact) 26.sp else 30.sp, lineHeight = 39.sp, fontWeight = FontWeight.W700),
                        )
                        if (!subtitle.isNullOrBlank()) MutedSmall(subtitle, maxLines = 1)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                content(PaddingValues(0.dp))
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(24.dp)) { floatingActionButton() }
    }
}

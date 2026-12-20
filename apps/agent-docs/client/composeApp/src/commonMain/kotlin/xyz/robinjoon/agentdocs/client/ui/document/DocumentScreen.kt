package xyz.robinjoon.agentdocs.client.ui.document

import xyz.robinjoon.agentdocs.client.ui.space.agentCredit
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import xyz.robinjoon.agentdocs.client.ClientAnchor
import xyz.robinjoon.agentdocs.client.ClientBlockChange
import xyz.robinjoon.agentdocs.client.ClientDocument
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.ClientThread
import xyz.robinjoon.agentdocs.client.backlinks
import xyz.robinjoon.agentdocs.client.commentAt
import xyz.robinjoon.agentdocs.client.decideSuggestion
import xyz.robinjoon.agentdocs.client.documentEvents
import xyz.robinjoon.agentdocs.client.editor.CommentAnchor
import xyz.robinjoon.agentdocs.client.editor.DocLinkSuggestion
import xyz.robinjoon.agentdocs.client.editor.DocumentEditor
import xyz.robinjoon.agentdocs.client.editor.EditorHost
import xyz.robinjoon.agentdocs.client.editor.ThreadMark
import xyz.robinjoon.agentdocs.client.editor.media.MediaContext
import xyz.robinjoon.agentdocs.client.editor.media.MediaPending
import xyz.robinjoon.agentdocs.client.react
import xyz.robinjoon.agentdocs.client.reattach
import xyz.robinjoon.agentdocs.client.searchTitles
import xyz.robinjoon.agentdocs.client.suggest
import xyz.robinjoon.agentdocs.client.transfer
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.InputGuard
import xyz.robinjoon.agentdocs.client.ui.LocalShell
import xyz.robinjoon.agentdocs.client.ui.NewDocumentRequest
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.WidthClass
import xyz.robinjoon.agentdocs.client.ui.common.ButtonKind
import xyz.robinjoon.agentdocs.client.ui.common.ConfirmDialog
import xyz.robinjoon.agentdocs.client.ui.common.ControlShape
import xyz.robinjoon.agentdocs.client.ui.common.DOCUMENT_STATUSES
import xyz.robinjoon.agentdocs.client.ui.common.GroupShape
import xyz.robinjoon.agentdocs.client.ui.common.Load
import xyz.robinjoon.agentdocs.client.ui.common.LoadingBox
import xyz.robinjoon.agentdocs.client.ui.common.MutedSmall
import xyz.robinjoon.agentdocs.client.ui.common.WebButton
import xyz.robinjoon.agentdocs.client.ui.common.WebEmptyState
import xyz.robinjoon.agentdocs.client.ui.common.WebIconButton
import xyz.robinjoon.agentdocs.client.ui.common.WebPage
import xyz.robinjoon.agentdocs.client.ui.common.badgeToneForStatus
import xyz.robinjoon.agentdocs.client.ui.common.relativeTime
import xyz.robinjoon.agentdocs.client.ui.common.rememberLoad
import xyz.robinjoon.agentdocs.client.ui.common.statusLabel
import xyz.robinjoon.agentdocs.client.ui.common.userMessage
import xyz.robinjoon.agentdocs.client.ui.features.DataEditTime
import xyz.robinjoon.agentdocs.client.ui.features.DocumentLifecycle
import xyz.robinjoon.agentdocs.client.ui.features.rememberCopyLink
import xyz.robinjoon.agentdocs.client.ui.navigation.PATH_RULE_TEXT
import xyz.robinjoon.agentdocs.client.ui.navigation.ancestorPaths
import xyz.robinjoon.agentdocs.client.ui.navigation.descendantCount
import xyz.robinjoon.agentdocs.client.ui.navigation.parentPath
import xyz.robinjoon.agentdocs.client.ui.navigation.pathProblem
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

/** How often an open, fully saved server document checks for changes made elsewhere when events are down. */
private const val REMOTE_CHECK_MILLIS = 30_000L

/** The web debounces title input by 800 ms before patching it. */
private const val TITLE_DEBOUNCE_MILLIS = 800L

/** The web's comment rail width beside the document from 1280 up. */
private val RAIL_WIDTH = 320.dp

/** S-04 document, laid out like the web's DocumentPage: header in the body column, comment rail beside it. */
@Composable
fun DocumentScreen(state: AppState, route: Route.Document) {
    val load = rememberLoad(route.id, state.session) { state.store.open(route.id) }
    when (val current = load.state) {
        Load.Loading -> LoadingBox(Modifier.fillMaxSize())
        is Load.Failed -> WebPage(title = null) {
            WebEmptyState(
                "문서를 열 수 없습니다",
                "지워졌거나 접근 권한이 없을 수 있습니다. ${current.error.userMessage()}",
            ) { WebButton("다시 시도", load::reload) }
        }
        is Load.Ready -> {
            val document = current.value
            if (document.summary.type == "flow") {
                // Flow documents belong to the flow owner's screen, like the web's document page switching on type.
                LaunchedEffect(document.id) { state.replace(state.flowRoute(document.summary.space, document.id, route.threadId)) }
                LoadingBox(Modifier.fillMaxSize())
            } else {
                DocumentContent(state, document, route)
            }
        }
    }
}

@Suppress("DEPRECATION") // LocalClipboardManager is the only plain-text clipboard in common code.
@Composable
private fun DocumentContent(state: AppState, initial: ClientDocument, route: Route.Document) {
    val shell = LocalShell.current
    val web = LocalWebColors.current
    val store = state.store
    val session = remember(initial.id) {
        DocumentSession(initial, state.scope, save = store::save, load = store::open)
    }
    val media = remember(session) { MediaPending() }
    val document = session.base
    val meta = session.meta
    val space = document.summary.space
    val clipboard = LocalClipboardManager.current
    val copyLink = rememberCopyLink()
    val scope = rememberCoroutineScope()

    // Touch opens for reading so a tap that stops scrolling does not raise the keyboard, like the web; a document
    // just created opens for editing.
    val touch = state.touchInput ?: (shell.width == WidthClass.COMPACT)
    var editing by remember(initial.id) { mutableStateOf(session.writable && (!touch || route.created)) }
    var finishing by remember { mutableStateOf(false) }
    val floatingEdit = touch && !editing && session.writable

    val threads = rememberLoad(document.id, state.session) { store.threads(document.id) }
    var filter by remember(initial.id) { mutableStateOf(ThreadFilter.OPEN) }
    var activeThread by remember(initial.id) { mutableStateOf(route.threadId) }
    var pending by remember(initial.id) { mutableStateOf<PendingComment?>(null) }
    var reanchoring by remember(initial.id) { mutableStateOf<ClientThread?>(null) }
    val wide = shell.sideNotes
    var railOpen by remember(initial.id) { mutableStateOf(route.threadId != null && !wide) }
    val docked = wide && !state.railCollapsed
    var scrollTarget by remember(initial.id) { mutableStateOf<String?>(null) }
    val revoked = session.revoked != null

    var pathOpen by remember { mutableStateOf(false) }
    var transferOpen by remember { mutableStateOf(false) }
    var confirmTrash by remember { mutableStateOf(false) }
    var showConflict by remember { mutableStateOf(false) }

    fun showRail() {
        if (wide) state.railCollapsed = false else railOpen = true
    }

    LaunchedEffect(initial.id) { runCatching { store.recordView(initial.id) } }
    // Deep links, like the web: #thread- opens the thread under 전체 with the rail shown and its anchor in view,
    // #block- scrolls to the block. Keyed on the route so a link into the open document applies too.
    LaunchedEffect(route.threadId, route.blockId) {
        route.threadId?.let { thread ->
            activeThread = thread
            pending = null
            filter = ThreadFilter.ALL
            showRail()
        }
        route.blockId?.let { scrollTarget = it }
    }
    LaunchedEffect(document.summary) {
        state.openDocument = document.summary
        state.currentSpace = space
        state.revealInTree(document.summary)
        val listed = state.documents[space]?.firstOrNull { it.id == document.id }
        if (listed == null || listed.path != document.summary.path || listed.title != document.summary.title) {
            state.refreshDocuments(space)
        }
    }
    LaunchedEffect(session.state is SaveState.Conflict) {
        if (session.state is SaveState.Conflict) showConflict = true
    }
    // Keyed on revocation so losing access cancels the stream and the polling at once, like the web closing
    // its events and lookups; nothing is read for this document after that.
    LaunchedEffect(session, state.isLocal, revoked) {
        if (state.isLocal || revoked) return@LaunchedEffect
        // Server change events stand in for the web's live updates; polling covers a dropped stream.
        launch {
            try {
                store.documentEvents(document.id).collect { event ->
                    when (event.type) {
                        "invalidate" -> {
                            session.refresh()
                            threads.reload()
                        }
                        // A new grant applies at once: saving pauses until the latest document confirms it.
                        "permission" -> session.recheckAccess()
                        "revoked" -> session.revoke(event.reason ?: "not_found")
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Polling below keeps the document fresh.
            }
        }
        while (true) {
            delay(REMOTE_CHECK_MILLIS)
            if (session.state == SaveState.Saved) session.refresh()
        }
    }
    fun copyInput() {
        val payload = buildJsonObject {
            put("id", document.id)
            put("space", space)
            put("title", meta.title)
            put("path", meta.path)
            put("status", meta.status)
            put("tags", JsonArray(meta.tags.map(::JsonPrimitive)))
            meta.assignee?.let { put("assignee", it) }
            put(
                "blocks",
                JsonArray(session.blocks.map { runCatching { Json.parseToJsonElement(it.text) }.getOrElse { _ -> JsonPrimitive(it.text) } }),
            )
        }
        clipboard.setText(AnnotatedString(payload.toString()))
        state.message("문서 정보와 본문을 클립보드에 복사했습니다.")
    }

    /** Saves after pending uploads finish, so a body never points at an asset still on its way. */
    suspend fun saveAll(): Boolean = media.awaitReady() && session.flush()

    DisposableEffect(session) {
        val guard = InputGuard(
            save = save@{
                // Without write access the input can only be copied, as the web's banner says.
                if (!session.writable) return@save !session.hasUnsaved
                val saved = saveAll()
                // Leaving asks the server to close the revision of this person's input, with the saved version.
                if (saved && session.base.version != initial.version) {
                    try {
                        store.finalizeDocument(session.base)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // The server closes the revision later on its own; the input itself is saved.
                    }
                }
                if (saved) session.inputTime.close(store, initial.id)
                saved
            },
            startSave = session::saveNow,
            problem = { unsavedReason(session) },
            copy = ::copyInput,
        )
        state.inputGuard = guard
        onDispose {
            if (state.inputGuard === guard) state.inputGuard = null
            if (state.openDocument?.id == initial.id) state.openDocument = null
            // Leaving writes only while this viewer may still write, like the web's pagehide check.
            if (session.writable) {
                session.saveNow()
                state.launch { if (session.flush()) session.inputTime.close(store, initial.id) }
            }
        }
    }

    fun switchBodyMode() {
        if (!editing) {
            editing = true
            return
        }
        finishing = true
        scope.launch {
            val saved = saveAll()
            finishing = false
            if (saved) editing = false else state.message("저장을 확인하지 못해 편집 상태를 유지합니다.")
        }
    }

    fun trash() {
        state.launch {
            if (!saveAll()) {
                state.message("저장하지 못한 입력이 있어 휴지통으로 옮기지 않았습니다.")
                return@launch
            }
            try {
                store.trash(document.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.message("휴지통으로 옮기지 못했습니다. ${e.userMessage()}")
                return@launch
            }
            state.inputGuard = null
            state.refreshDocuments(space)
            state.replace(Route.Space(space))
            state.messageWithAction("‘${meta.title.ifBlank { meta.path }}’ 문서를 휴지통으로 옮겼습니다", "되돌리기") {
                runCatching { store.untrash(document.id) }
                    .onSuccess {
                        state.refreshDocuments(space)
                        state.navigate(Route.Document(document.id))
                    }
                    .onFailure { state.message("되돌리지 못했습니다. ${it.userMessage()}") }
            }
        }
    }

    /** Runs a thread action, reports a failure, and reloads the threads either way. */
    fun act(failure: String, action: suspend () -> Unit) {
        state.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.message("$failure ${e.userMessage()}")
            }
            threads.reload()
        }
    }

    suspend fun attempt(failure: String, action: suspend () -> Unit): Boolean = try {
        action()
        threads.reload()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        state.message("$failure ${e.userMessage()}")
        false
    }

    fun startComment(anchor: CommentAnchor?) {
        reanchoring = null
        activeThread = null
        pending = PendingComment(anchor)
        showRail()
    }

    val remote = !state.isLocal
    val actions = ThreadActions(
        reply = { thread, body -> attempt("답글을 남기지 못했습니다.") { store.reply(thread.id, body) } },
        resolve = { thread -> act("해결하지 못했습니다.") { store.resolve(thread.id, true) } },
        reopen = { thread -> act("다시 열지 못했습니다.") { store.resolve(thread.id, false) } },
        editComment = { comment, body -> attempt("댓글을 고치지 못했습니다.") { store.editComment(comment.id, body) } },
        deleteComment = { comment -> act("댓글을 지우지 못했습니다.") { store.deleteComment(comment.id) } },
        react = if (remote) { thread, emoji, add -> act("반응을 남기지 못했습니다.") { store.react(thread.id, emoji, add) } } else null,
        suggest = if (remote) { thread, before, after ->
            attempt("수정 제안을 보내지 못했습니다.") { store.suggest(thread.id, thread.anchor, before, after) }
        } else null,
        decide = if (remote) { commentId, accept ->
            act(if (accept) "제안을 수락하지 못했습니다." else "제안을 거절하지 못했습니다.") {
                store.decideSuggestion(commentId, accept)
                session.refresh()
            }
        } else null,
        startReanchor = { thread ->
            reanchoring = thread
            editing = editing || session.writable
            state.message("다시 달 텍스트를 선택하세요.")
        },
        openRevision = { revision -> state.navigate(Route.History(document.id, replyRevision = revision)) },
    )

    val threadList = threads.value.orEmpty()
    val mentionLogins = remember(state.login, threadList, document) { mentionCandidates(state.login, document, threadList) }
    val documentUrl = state.webUrl("/s/$space/d/${document.id}")
    // A revoked viewer has no permission left; comments stay open while a permission change is checked.
    val canComment = document.canComment && !revoked

    val host = EditorHost(
        threads = threadList.filter { it.status != "resolved" }.mapNotNull { it.toMark() },
        activeThreadId = activeThread,
        onComment = if (canComment) { anchor -> startComment(anchor) } else null,
        onActivateThread = { id ->
            activeThread = id
            pending = null
            showRail()
        },
        onCopyBlockLink = documentUrl?.let { url ->
            { blockId: String -> if (copyLink("$url#block-$blockId")) state.message("블록 링크를 복사했습니다") }
        },
        reanchoring = reanchoring != null,
        onReanchor = { anchor ->
            val thread = reanchoring
            reanchoring = null
            if (thread != null) act("댓글을 다시 달지 못했습니다.") { store.reattach(thread.id, anchor.toClient()) }
        },
        onOpenDocument = { id -> state.navigate(Route.Document(id)) },
        searchDocuments = if (remote) { query ->
            store.searchTitles(query).take(8).map { DocLinkSuggestion(it.id, it.title, state.space(it.space)?.name ?: it.space) }
        } else null,
        mentionLogins = mentionLogins,
        agentChanges = remember(document.blockChanges) { recentAgentChanges(document.blockChanges) },
        scrollToBlock = scrollTarget,
        onMessage = state::message,
    )

    val rail: @Composable (Modifier, (() -> Unit)?, (() -> Unit)?) -> Unit = { modifier, onCollapse, onClose ->
        CommentRail(
            threads = threads.value,
            loadError = (threads.state as? Load.Failed)?.let { "댓글을 불러오지 못했습니다. ${it.error.userMessage()}" },
            onRetry = threads::reload,
            login = state.login ?: "나",
            canComment = canComment,
            canEdit = document.canEdit && !revoked,
            filter = filter,
            onFilter = { filter = it },
            activeThreadId = activeThread,
            onActivate = { thread ->
                activeThread = thread.id
                pending = null
            },
            pending = pending,
            pendingQuote = when (val anchor = pending?.anchor) {
                null -> "문서 전체"
                is CommentAnchor.Text -> anchor.quote
                is CommentAnchor.Cell -> anchor.quote
                is CommentAnchor.Block -> "블록"
            },
            onDocumentComment = { startComment(null) },
            onCancelPending = { pending = null },
            onStart = { body ->
                val anchor = pending?.anchor
                // An anchor must point at saved text, so pending input is saved first, like the web.
                if (anchor != null && !saveAll()) {
                    state.message("본문을 저장한 뒤 댓글을 달 수 있습니다.")
                    false
                } else attempt("댓글을 남기지 못했습니다.") {
                    if (anchor == null || !remote) {
                        store.comment(document.id, body, anchor?.blockId)
                    } else {
                        activeThread = store.commentAt(document.id, body, anchor.toClient()).id
                    }
                    pending = null
                    filter = if (filter == ThreadFilter.DETACHED) ThreadFilter.OPEN else filter
                }
            },
            actions = actions,
            onCollapse = onCollapse,
            onClose = onClose,
            modifier = modifier,
            mentionLogins = mentionLogins,
            documentId = document.id,
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(web.paper)) {
        val compact = maxWidth < 768.dp
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                MediaContext(state, document, media) {
                    DocumentEditor(
                        documentId = document.id,
                        blocks = session.blocks,
                        onChange = session::edit,
                        modifier = Modifier.fillMaxSize(),
                        readOnly = !(editing && session.writable),
                        header = {
                            DocumentHeader(
                                state = state,
                                session = session,
                                compact = compact,
                                bodyMode = if (session.writable && !floatingEdit) {
                                    when {
                                        finishing -> "저장 확인 중…"
                                        editing -> "편집 마치기"
                                        else -> "본문 편집"
                                    }
                                } else null,
                                bodyModeEnabled = !finishing && session.state !is SaveState.Conflict,
                                onBodyMode = ::switchBodyMode,
                                onPath = { pathOpen = true },
                                onTransfer = { transferOpen = true },
                                onTrash = { confirmTrash = true },
                                onCopyLink = documentUrl?.let { url ->
                                    { if (copyLink(url)) state.message("문서 링크를 복사했습니다") else state.message("링크를 복사하지 못했습니다.") }
                                },
                                onRetry = session::saveNow,
                                onCopy = ::copyInput,
                                onConflict = { showConflict = true },
                                onLifecycleChanged = { scope.launch { session.refresh() } },
                                onRecheck = { scope.launch { session.recheckAccess() } },
                            )
                        },
                        host = host,
                        footer = { DocumentFooter(state, session) },
                    )
                }
            }
            if (docked && document.summary.type == "doc") {
                Box(Modifier.width(1.dp).fillMaxHeight().background(web.line))
                rail(Modifier.width(RAIL_WIDTH).fillMaxHeight(), { state.railCollapsed = true }, null)
            }
        }
        if (!docked) {
            Column(
                Modifier.align(Alignment.BottomEnd).padding(20.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (floatingEdit) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .shadow(6.dp, CircleShape)
                            .background(web.action, CircleShape)
                            .clickable(role = Role.Button, enabled = session.state !is SaveState.Conflict) { switchBodyMode() }
                            .semantics { contentDescription = "본문 편집" },
                        contentAlignment = Alignment.Center,
                    ) { Icon(AppIcons.Edit, null, tint = web.onAction, modifier = Modifier.size(24.dp)) }
                }
                RailToggle(
                    count = threadList.count { it.status != "resolved" },
                    label = if (wide) "댓글 펼치기" else "댓글",
                    onClick = ::showRail,
                )
            }
        }
        if (!wide && railOpen) {
            // The web's rail drawer: a modal sheet from the right edge over a dimmed page.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { railOpen = false },
            )
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .widthIn(max = 380.dp)
                    .fillMaxWidth(0.92f)
                    .background(web.paper),
            ) {
                rail(Modifier.fillMaxSize(), null) { railOpen = false }
            }
        }
    }

    if (pathOpen) {
        PathDialog(meta.path, onSave = { path ->
            session.editMeta(session.meta.copy(path = path))
            pathOpen = false
        }, onDismiss = { pathOpen = false })
    }
    if (transferOpen) {
        TransferDialog(state, document, meta.path, onDismiss = { transferOpen = false }) { target, path ->
            if (!saveAll()) {
                state.message("저장하지 못한 입력이 있어 이사하지 않았습니다.")
                return@TransferDialog false
            }
            try {
                val moved = store.transfer(session.base, target, path)
                transferOpen = false
                state.inputGuard = null
                state.refreshDocuments(space)
                state.refreshDocuments(target)
                state.replace(Route.Document(moved.id))
                state.message("‘${moved.title}’ 문서를 이사했습니다")
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.message("이사하지 못했습니다. ${e.userMessage()}")
                false
            }
        }
    }
    val conflict = session.state as? SaveState.Conflict
    if (showConflict && conflict != null) {
        ConflictDialog(
            merge = conflict.merge,
            onResolve = { choices, order ->
                session.resolve(choices, order)
                showConflict = session.state is SaveState.Conflict
            },
            onDismiss = { showConflict = false },
        )
    }
    if (confirmTrash) {
        val under = descendantCount(state.documents[space].orEmpty(), document.summary.path)
        ConfirmDialog(
            title = "휴지통으로 이동",
            body = (if (under > 0) "이 문서와 하위 문서 ${under}개를 휴지통으로 옮깁니다." else "이 문서를 휴지통으로 옮깁니다.") +
                " 스페이스의 휴지통에서 복원할 수 있습니다.",
            confirm = "휴지통으로 이동",
            destructive = true,
            onConfirm = {
                confirmTrash = false
                trash()
            },
            onDismiss = { confirmTrash = false },
        )
    }
    if (state.pendingLeave != null) {
        val reason = unsavedReason(session)
        AlertDialog(
            onDismissRequest = state::stay,
            title = { Text("저장하지 않은 입력이 있습니다") },
            text = { Text("$reason 떠나면 이 입력을 잃습니다. 먼저 입력을 복사해 둘 수 있습니다.") },
            confirmButton = {
                TextButton(onClick = state::forceLeave) { Text("버리고 떠나기", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = ::copyInput) { Text("입력 복사") }
                    TextButton(onClick = state::stay) { Text("머물기") }
                }
            },
        )
    }
}

/** The server's anchor shape for an editor anchor. */
internal fun CommentAnchor.toClient(): ClientAnchor = when (this) {
    is CommentAnchor.Text -> ClientAnchor("text", blockId, quote, start, end)
    is CommentAnchor.Cell -> ClientAnchor("cell", blockId, quote, rowId = rowId, columnId = columnId)
    is CommentAnchor.Block -> ClientAnchor("block", blockId)
}

/** The editor highlight of a thread; detached threads light their whole block, like the web. */
internal fun ClientThread.toMark(): ThreadMark? {
    val block = anchor.blockId ?: blockId ?: return null
    val target = when (anchor.kind) {
        "text" -> CommentAnchor.Text(block, anchor.start ?: 0, anchor.end ?: 0, anchor.quote ?: quote.orEmpty())
        "cell" -> CommentAnchor.Cell(block, anchor.rowId.orEmpty(), anchor.columnId.orEmpty(), anchor.quote ?: quote.orEmpty())
        else -> CommentAnchor.Block(block)
    }
    val ranged = anchor.kind == "text" && !detached
    return ThreadMark(id, target, if (ranged) anchor.start else null, if (ranged) anchor.end else null)
}

@Composable
private fun RailToggle(count: Int, label: String, onClick: () -> Unit) {
    val web = LocalWebColors.current
    Row(
        Modifier
            .height(44.dp)
            .shadow(4.dp, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .background(web.paper)
            .border(1.dp, web.line, RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp)
            .semantics { contentDescription = "$label, 열린 댓글 ${count}개" },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Comment, null, tint = web.ink, modifier = Modifier.size(16.dp))
        if (count > 0) {
            Text(
                if (count > 99) "99+" else "$count",
                color = web.paper,
                style = TextStyle(fontSize = 11.sp, lineHeight = 18.sp, fontWeight = FontWeight.W700),
                modifier = Modifier.padding(start = 2.dp).background(web.ink, CircleShape).padding(horizontal = 6.dp),
            )
        }
    }
}

/** The web's DocumentAccessBanner reason for a session that cannot write. */
private fun accessReason(session: DocumentSession): String = when {
    session.revoked == "unauthenticated" -> "로그인이 필요합니다."
    session.revoked != null -> "현재 문서에 접근할 수 없습니다."
    session.resuming || session.recoveryError != null -> "권한을 확인할 때까지 저장을 중단합니다."
    session.base.permission == "comment" -> "댓글은 남길 수 있지만 본문을 편집할 권한이 없습니다."
    session.base.permission == "read" -> "읽기 권한만 있습니다."
    else -> "현재 읽기 전용입니다."
}

/**
 * The web's warning box for a viewer who cannot write: why, a reminder that unsaved input is still here, 입력 복사,
 * and 권한 다시 확인 when the recheck failed.
 */
@Composable
private fun AccessBanner(session: DocumentSession, onCopy: () -> Unit, onRecheck: () -> Unit) {
    val web = LocalWebColors.current
    var copied by remember { mutableStateOf(false) }
    val text = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(ControlShape)
            .background(web.warnBg)
            .border(1.dp, web.warn, ControlShape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(accessReason(session), color = web.warn, style = text.copy(fontWeight = FontWeight.W700))
        Text("저장하지 못한 입력은 이 창에 남아 있습니다. 닫기 전에 문서 정보와 본문을 복사해 두세요.", color = web.warn, style = text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            WebButton("입력 복사", {
                onCopy()
                copied = true
            })
            if (copied) Text("입력을 복사했습니다.", color = web.warn, style = text)
        }
        session.recoveryError?.let { error ->
            Text("권한을 다시 확인하지 못했습니다. 본문과 손그림 입력은 보존됩니다. $error", color = web.warn, style = text)
            WebButton("권한 다시 확인", onRecheck, small = true, enabled = !session.resuming)
        }
    }
}

/** Topbar, title, meta row and save problems: the web's DocumentHeader. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DocumentHeader(
    state: AppState,
    session: DocumentSession,
    compact: Boolean,
    bodyMode: String?,
    bodyModeEnabled: Boolean,
    onBodyMode: () -> Unit,
    onPath: () -> Unit,
    onTransfer: () -> Unit,
    onTrash: () -> Unit,
    onCopyLink: (() -> Unit)?,
    onRetry: () -> Unit,
    onCopy: () -> Unit,
    onConflict: () -> Unit,
    onLifecycleChanged: () -> Unit,
    onRecheck: () -> Unit,
) {
    val web = LocalWebColors.current
    val document = session.base
    val meta = session.meta
    val editable = session.writable
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        // The web puts the access banner and the recheck notice above the top bar, first in the body column.
        if (!editable) AccessBanner(session, onCopy, onRecheck)
        if (session.resuming) {
            Text(
                "최신 문서를 확인하고 있습니다.",
                color = web.muted,
                style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp),
                modifier = Modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Breadcrumb(state, document, meta, editable, onPath, Modifier.weight(1f, fill = false))
            Spacer(Modifier.weight(1f))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (session.revoked == null) DocumentLifecycle(state, document, onLifecycleChanged)
                SaveIndicator(session.state)
                WebButton("기록", { state.navigate(Route.History(document.id)) }, small = true, kind = ButtonKind.GHOST, icon = AppIcons.History)
                if (onCopyLink != null) WebButton("링크 복사", onCopyLink, small = true, kind = ButtonKind.GHOST, icon = AppIcons.Link)
                if (editable) DocumentMenu(onPath, onTransfer, onTrash)
            }
        }
        TitleField(session, editable, compact)
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            StatusSelect(meta.status, editable) { session.editMeta(session.meta.copy(status = it)) }
            MetaInput("태그", meta.tags.joinToString(", "), "쉼표로 구분", editable) { value ->
                session.editMeta(session.meta.copy(tags = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()))
            }
            MetaInput("담당", meta.assignee.orEmpty(), "GitHub 로그인", editable) { value ->
                session.editMeta(session.meta.copy(assignee = value.trim().removePrefix("@").ifEmpty { null }))
            }
            if (bodyMode != null) {
                Spacer(Modifier.weight(1f))
                WebButton(
                    bodyMode,
                    onBodyMode,
                    small = true,
                    kind = ButtonKind.PLAIN,
                    enabled = bodyModeEnabled,
                    modifier = Modifier.widthIn(min = 96.dp),
                )
            }
        }
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val s = session.state) {
                is SaveState.Failed -> Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(GroupShape)
                        .background(web.dangerBg)
                        .border(1.dp, web.danger, GroupShape)
                        .padding(12.dp)
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("문서를 저장하지 못했습니다.", color = web.danger, style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp, fontWeight = FontWeight.W700))
                    Text(
                        "${s.message} " + if (editable) "이 창을 닫기 전에 다시 저장하세요." else "저장하지 못한 입력을 복사해 두세요.",
                        color = web.ink,
                        style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (editable) WebButton("다시 저장", onRetry, kind = ButtonKind.PRIMARY)
                        WebButton("입력 복사", onCopy)
                    }
                }
                is SaveState.Conflict -> Notice(
                    "다른 곳의 변경과 겹치는 블록 ${s.merge.conflicts.size}개가 있습니다. 입력은 그대로 남아 있습니다.",
                    web.warnBg,
                ) { WebButton("충돌 해결", onConflict, small = true) }
                else -> Unit
            }
            session.notice?.let { notice ->
                Notice(notice, web.surface) { WebButton("확인", { session.notice = null }, small = true) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Breadcrumb(
    state: AppState,
    document: ClientDocument,
    meta: DocumentMeta,
    editable: Boolean,
    onPath: () -> Unit,
    modifier: Modifier,
) {
    val web = LocalWebColors.current
    val space = document.summary.space
    val small = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp)
    val listed = state.documents[space].orEmpty()
    FlowRow(
        modifier.semantics { contentDescription = "위치" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            state.space(space)?.name ?: space,
            color = web.muted,
            style = small,
            modifier = Modifier.clickable(role = Role.Button) { state.navigate(Route.Space(space)) },
        )
        Text("·", color = web.muted, style = small)
        ancestorPaths(meta.path).forEach { path ->
            val crumb = listed.firstOrNull { it.path == path }
            Text(
                crumb?.title?.ifBlank { null } ?: path.substringAfterLast('/'),
                color = web.muted,
                style = small,
                modifier = if (crumb != null) Modifier.clickable(role = Role.Button) { state.navigate(state.documentRoute(crumb)) } else Modifier,
            )
            Text("/", color = web.muted, style = small)
        }
        // The web marks the leaf .mono, but its --font-mono is undefined, so it renders in the body font.
        val leaf = meta.path.substringAfterLast('/')
        Text(
            leaf,
            color = web.muted,
            style = small,
            modifier = if (editable) {
                Modifier.clickable(role = Role.Button, onClick = onPath).semantics { contentDescription = "${meta.path} · 경로 바꾸기" }
            } else Modifier,
        )
        Text("· 리비전 ${document.revision}", color = web.muted, style = small)
    }
}

@Composable
private fun DocumentMenu(onPath: () -> Unit, onTransfer: () -> Unit, onTrash: () -> Unit) {
    val web = LocalWebColors.current
    var open by remember { mutableStateOf(false) }
    Box {
        WebIconButton(AppIcons.More, "문서 메뉴", { open = !open })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val item = TextStyle(fontSize = 14.sp, lineHeight = 21.sp)
            DropdownMenuItem(text = { Text("경로 바꾸기", style = item) }, onClick = {
                open = false
                onPath()
            })
            DropdownMenuItem(text = { Text("다른 스페이스로 이사", style = item) }, onClick = {
                open = false
                onTransfer()
            })
            DropdownMenuItem(
                text = { Text("휴지통으로 이동", style = item, color = web.danger) },
                leadingIcon = { Icon(AppIcons.Trash, null, tint = web.danger, modifier = Modifier.size(14.dp)) },
                onClick = {
                    open = false
                    onTrash()
                },
            )
        }
    }
}

@Composable
private fun SaveIndicator(state: SaveState) {
    val web = LocalWebColors.current
    val (text, color) = when (state) {
        SaveState.Saved -> "저장됨" to web.ok
        SaveState.Pending -> "저장 대기" to web.muted
        SaveState.Saving -> "저장 중…" to web.muted
        is SaveState.Failed -> "저장 실패" to web.danger
        is SaveState.Conflict -> "충돌" to web.warn
    }
    val icon = when (state) {
        is SaveState.Failed, is SaveState.Conflict -> AppIcons.Warning
        SaveState.Saved -> AppIcons.Check
        else -> AppIcons.History
    }
    Row(
        Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = "저장 상태, $text"
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(15.dp))
        Text(
            text,
            color = color,
            style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp, fontWeight = if (state is SaveState.Failed) FontWeight.W600 else FontWeight.W400),
        )
    }
}

/** The web's title textarea: no line breaks, saved 800 ms after typing stops or when focus leaves. */
@Composable
private fun TitleField(session: DocumentSession, editable: Boolean, compact: Boolean) {
    val web = LocalWebColors.current
    val focus = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var title by remember(session) { mutableStateOf(session.meta.title) }
    LaunchedEffect(session.meta.title) { if (!focused) title = session.meta.title }
    LaunchedEffect(title) {
        if (title == session.meta.title) return@LaunchedEffect
        delay(TITLE_DEBOUNCE_MILLIS)
        session.editMeta(session.meta.copy(title = title))
    }
    val size = if (compact) 28 else 38
    val style = TextStyle(fontSize = size.sp, lineHeight = (size * 1.3f).sp, fontWeight = FontWeight.W700, color = web.ink)
    BasicTextField(
        value = title,
        onValueChange = { title = it.replace(Regex("[\\r\\n]+"), " ") },
        readOnly = !editable,
        textStyle = style,
        cursorBrush = SolidColor(web.ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (!it.isFocused && title != session.meta.title) session.editMeta(session.meta.copy(title = title)) }
            .onPreviewKeyEvent { event ->
                val enter = event.type == KeyEventType.KeyDown && event.key == Key.Enter
                if (enter) focus.clearFocus()
                enter
            }
            .semantics { contentDescription = "제목" },
        decorationBox = { inner ->
            Box {
                if (title.isEmpty()) Text("제목 없음", style = style.copy(color = web.muted))
                inner()
            }
        },
    )
}

/** The status pill that opens the four document statuses, the web's StatusSelect. */
@Composable
private fun StatusSelect(status: String, editable: Boolean, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val web = LocalWebColors.current
    val (background, content) = when (badgeToneForStatus(status)) {
        xyz.robinjoon.agentdocs.client.ui.common.BadgeTone.REVIEW -> web.warnBg to web.warn
        xyz.robinjoon.agentdocs.client.ui.common.BadgeTone.CONFIRMED -> web.okBg to web.ok
        xyz.robinjoon.agentdocs.client.ui.common.BadgeTone.ARCHIVED -> web.archivedBg to web.archived
        else -> web.surface to web.muted
    }
    Box {
        Row(
            Modifier
                .clip(CircleShape)
                .background(background)
                .clickable(enabled = editable, role = Role.DropdownList) { open = true }
                .padding(start = 10.dp, end = 8.dp, top = 1.dp, bottom = 1.dp)
                .semantics { contentDescription = "문서 상태, ${statusLabel(status)}" },
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(statusLabel(status), color = content, style = TextStyle(fontSize = 12.sp, lineHeight = 20.sp, fontWeight = FontWeight.W600))
            if (editable) Icon(AppIcons.ExpandMore, null, tint = content, modifier = Modifier.size(12.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DOCUMENT_STATUSES.forEach { value ->
                DropdownMenuItem(
                    text = { Text(statusLabel(value), style = TextStyle(fontSize = 14.sp)) },
                    trailingIcon = if (value == status) ({ Icon(AppIcons.Check, null, Modifier.size(14.dp)) }) else null,
                    onClick = {
                        open = false
                        if (value != status) onChange(value)
                    },
                )
            }
        }
    }
}

/** The web's meta field: a faint label and a borderless 156-wide input that outlines on hover and focus. */
@Composable
private fun MetaInput(label: String, value: String, placeholder: String, editable: Boolean, onCommit: (String) -> Unit) {
    val web = LocalWebColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    var draft by remember(value) { mutableStateOf(value) }
    val focus = LocalFocusManager.current
    val style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp, color = web.muted)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = web.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp))
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            enabled = editable,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(web.ink),
            interactionSource = interaction,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier
                .width(156.dp)
                .hoverable(interaction)
                .clip(RoundedCornerShape(4.dp))
                .background(if ((hovered && editable) || focused) web.paper else Color.Transparent)
                .border(1.dp, if ((hovered && editable) || focused) web.edge else Color.Transparent, RoundedCornerShape(4.dp))
                .onFocusChanged { if (!it.isFocused && draft != value) onCommit(draft) }
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .semantics { contentDescription = label },
            decorationBox = { inner ->
                Box {
                    if (draft.isEmpty()) Text(placeholder, style = style.copy(color = web.muted.copy(alpha = 0.7f)))
                    inner()
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Notice(text: String, container: Color, actions: @Composable () -> Unit = {}) {
    val web = LocalWebColors.current
    FlowRow(
        Modifier.fillMaxWidth().clip(GroupShape).background(container).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = web.ink, style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp), modifier = Modifier.weight(1f, fill = false))
        actions()
    }
}

/** After the body: favorite and backlinks, edit time, then the child documents, in the web's order. */
@Composable
private fun DocumentFooter(state: AppState, session: DocumentSession) {
    val web = LocalWebColors.current
    val document = session.base
    val space = document.summary.space
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DocumentNavigation(state, document)
        DataEditTime(state, document.id)
        val children = state.documents[space].orEmpty()
            .filter { parentPath(it.path) == session.meta.path }
            .sortedBy { it.title }
        if (children.isNotEmpty() || session.writable) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
                    .drawTopLine(web.line)
                    .padding(top = 16.dp)
                    .semantics { contentDescription = "하위 문서" },
            ) {
                if (children.isNotEmpty()) {
                    Text(
                        "하위 문서",
                        color = web.muted,
                        style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.W600),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    children.forEach { child -> ChildRow(child) { state.navigate(state.documentRoute(child)) } }
                    Spacer(Modifier.height(8.dp))
                }
                if (session.writable) {
                    WebButton(
                        "하위 문서 추가",
                        { state.newDocument = NewDocumentRequest(space, session.meta.path) },
                        small = true,
                        kind = ButtonKind.GHOST,
                        icon = AppIcons.Add,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChildRow(child: ClientSummary, onOpen: () -> Unit) {
    val web = LocalWebColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(ControlShape)
            .background(if (hovered) web.wash else Color.Transparent)
            .hoverable(interaction)
            .clickable(role = Role.Button, interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Document, null, tint = web.ink, modifier = Modifier.size(14.dp))
        Text(child.title.ifBlank { child.path }, color = web.ink, style = TextStyle(fontSize = 15.sp, lineHeight = 24.sp))
    }
}

/** The web's DocumentNavigation: 즐겨찾기 and the documents linking here. */
@Composable
private fun DocumentNavigation(state: AppState, document: ClientDocument) {
    val web = LocalWebColors.current
    val favorite = rememberLoad(document.id, state.session) { state.store.isFavorite(document.id) }
    val links = rememberLoad(document.id, state.session, "links") {
        if (state.isLocal) null else state.store.backlinks(document.id)
    }
    var busy by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { contentDescription = "문서 탐색" }) {
        val on = favorite.value == true
        WebButton(
            if (on) "즐겨찾기 해제" else "즐겨찾기",
            {
                busy = true
                state.launch {
                    try {
                        state.store.favorite(document.id, !on)
                        favorite.reload()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        state.message("즐겨찾기를 바꾸지 못했습니다. ${e.userMessage()}")
                    }
                    busy = false
                }
            },
            enabled = !busy && favorite.state is Load.Ready,
            modifier = Modifier.align(Alignment.Start),
        )
        if (!state.isLocal) {
            val list = links.value
            Text(
                "이 문서를 링크한 문서" + (list?.let { " (${it.size})" } ?: ""),
                color = web.ink,
                style = MaterialTheme.typography.titleLarge,
            )
            when (val current = links.state) {
                Load.Loading -> MutedSmall("불러오는 중…")
                is Load.Failed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(current.error.userMessage(), color = web.danger, style = TextStyle(fontSize = 13.sp))
                    WebButton("다시 시도", links::reload, small = true)
                }
                is Load.Ready -> list.orEmpty().forEach { entry ->
                    Text(
                        "${state.space(entry.space)?.name ?: entry.space} · ${entry.title}",
                        color = web.action,
                        style = TextStyle(fontSize = 15.sp, lineHeight = 24.sp),
                        modifier = Modifier.clickable(role = Role.Button) { state.navigate(state.documentRoute(entry)) },
                    )
                }
            }
        }
    }
}

private fun Modifier.drawTopLine(color: Color): Modifier = drawBehind {
    drawLine(color, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
}

/** The web's PathDialog: one path field with the path rule. */
@Composable
private fun PathDialog(path: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(path) }
    val problem = pathProblem(value.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("경로 바꾸기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MutedSmall("경로")
                WebTextArea(value, { value = it.replace("\n", "") }, "guides/setup", minHeight = 36)
                MutedSmall("폴더를 바꾸면 문서가 옮겨집니다. 예: guides/setup")
                if (problem != null && value.isNotBlank()) Text(problem, color = LocalWebColors.current.danger, style = TextStyle(fontSize = 13.sp))
            }
        },
        confirmButton = {
            WebButton("저장", { onSave(value.trim()) }, kind = ButtonKind.PRIMARY, enabled = problem == null && value.trim() != path)
        },
        dismissButton = { WebButton("취소", onDismiss) },
    )
}

/** The web's TransferDialog: target space and path, then 이사. */
@Composable
private fun TransferDialog(
    state: AppState,
    document: ClientDocument,
    path: String,
    onDismiss: () -> Unit,
    onTransfer: suspend (String, String) -> Boolean,
) {
    val targets = state.spaces.filter { it.canEdit && !it.archived && it.slug != document.summary.space }
    var target by remember { mutableStateOf(targets.firstOrNull()?.slug) }
    var value by remember { mutableStateOf(path) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val problem = pathProblem(value.trim())
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("다른 스페이스로 이사") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MutedSmall("목적 스페이스")
                Box {
                    WebButton(
                        state.space(target)?.name ?: "옮길 수 있는 스페이스가 없습니다",
                        { picking = true },
                        enabled = targets.isNotEmpty(),
                        icon = AppIcons.ExpandMore,
                    )
                    DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                        targets.forEach { space ->
                            DropdownMenuItem(text = { Text(space.name) }, onClick = {
                                target = space.slug
                                picking = false
                            })
                        }
                    }
                }
                MutedSmall("목적 경로")
                WebTextArea(value, { value = it.replace("\n", "") }, "guides/setup", minHeight = 36)
                if (problem != null && value.isNotBlank()) Text(PATH_RULE_TEXT, color = LocalWebColors.current.danger, style = TextStyle(fontSize = 13.sp))
            }
        },
        confirmButton = {
            WebButton("이사", {
                val chosen = target ?: return@WebButton
                busy = true
                scope.launch {
                    onTransfer(chosen, value.trim())
                    busy = false
                }
            }, kind = ButtonKind.PRIMARY, enabled = !busy && target != null && problem == null)
        },
        dismissButton = { WebButton("취소", onDismiss, enabled = !busy) },
    )
}

private fun unsavedReason(session: DocumentSession): String {
    if (session.revoked != null) return accessReason(session) + " 저장하지 못한 입력은 이 창에 남아 있습니다."
    return when (val state = session.state) {
        is SaveState.Failed -> state.message
        is SaveState.Conflict -> "다른 곳의 변경과 겹치는 블록이 있어 저장하지 않았습니다."
        else -> "아직 저장하지 못한 입력이 있습니다."
    }
}

/** How long the web counts an agent's block change as recent for the change bar. */
private const val RECENT_AGENT_CHANGE_MILLIS = 24 * 60 * 60 * 1000L

/** Blocks an agent changed within a day, labeled like the web: "Claude · 2분 전 · rev 15". */
@OptIn(ExperimentalTime::class)
/**
 * The web's mentionCandidates: the viewer, the assignee, every comment author and block editor, once each in that
 * order. An agent counts as the person it acted for; one without a known login is left out.
 */
internal fun mentionCandidates(login: String?, document: ClientDocument, threads: List<ClientThread>): List<String> =
    (listOfNotNull(login, document.assignee) +
        threads.flatMap { thread -> thread.comments.map { it.authorLogin.ifBlank { if (it.agent) "" else it.author } } } +
        document.blockChanges.map { it.actorLogin.ifBlank { if (it.agent) "" else it.actor } })
        .map { it.trimStart('@') }
        .filter { it.isNotBlank() }
        .distinct()

internal fun recentAgentChanges(
    changes: List<ClientBlockChange>,
    nowMillis: Long = Clock.System.now().toEpochMilliseconds(),
): Map<String, String> = changes
    .filter { change ->
        val at = runCatching { Instant.parse(change.at).toEpochMilliseconds() }.getOrNull()
        change.agent && at != null && nowMillis - at <= RECENT_AGENT_CHANGE_MILLIS
    }
    // The web's actorShortName: the agent's name without its host.
    .associate { it.blockId to "${agentCredit(it.actor, "").label} · ${relativeTime(it.at, nowMillis)} · rev ${it.revision}" }

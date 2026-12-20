package xyz.robinjoon.agentdocs.client.ui.document

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.ClientComment
import xyz.robinjoon.agentdocs.client.ClientSuggestion
import xyz.robinjoon.agentdocs.client.ClientThread
import xyz.robinjoon.agentdocs.client.editor.CommentAnchor
import xyz.robinjoon.agentdocs.client.ui.LocalKeepTopBar
import xyz.robinjoon.agentdocs.client.ui.common.ActorChip
import xyz.robinjoon.agentdocs.client.ui.common.BadgeTone
import xyz.robinjoon.agentdocs.client.ui.common.ButtonKind
import xyz.robinjoon.agentdocs.client.ui.common.ConfirmDialog
import xyz.robinjoon.agentdocs.client.ui.common.ControlShape
import xyz.robinjoon.agentdocs.client.ui.common.GroupShape
import xyz.robinjoon.agentdocs.client.ui.common.MutedSmall
import xyz.robinjoon.agentdocs.client.ui.common.WebBadge
import xyz.robinjoon.agentdocs.client.ui.common.WebButton
import xyz.robinjoon.agentdocs.client.ui.common.WebIconButton
import xyz.robinjoon.agentdocs.client.ui.common.WebSegmented
import xyz.robinjoon.agentdocs.client.ui.common.relativeTime
import xyz.robinjoon.agentdocs.client.ui.space.agentCredit
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

/** The web's comment filters: 열림, 전체, 분리됨. */
enum class ThreadFilter(val label: String) { OPEN("열림"), ALL("전체"), DETACHED("분리됨") }

fun filterThreads(threads: List<ClientThread>, filter: ThreadFilter): List<ClientThread> = when (filter) {
    ThreadFilter.OPEN -> threads.filter { it.status != "resolved" }
    ThreadFilter.DETACHED -> threads.filter { it.detached }
    ThreadFilter.ALL -> threads
}

fun threadStatusLabel(status: String): String = when (status) {
    "answered" -> "답변함"
    "resolved" -> "해결됨"
    else -> "열림"
}

/** A new thread waiting for its first comment: on the whole document when [anchor] is null. */
data class PendingComment(val anchor: CommentAnchor?)

/** What the rail can do with a thread; each returns true when the server took it. */
class ThreadActions(
    val reply: suspend (ClientThread, String) -> Boolean,
    val resolve: (ClientThread) -> Unit,
    val reopen: (ClientThread) -> Unit,
    val editComment: suspend (ClientComment, String) -> Boolean,
    val deleteComment: (ClientComment) -> Unit,
    val react: ((ClientThread, String, Boolean) -> Unit)?,
    val suggest: (suspend (ClientThread, String, String) -> Boolean)?,
    val decide: ((String, Boolean) -> Unit)?,
    val startReanchor: (ClientThread) -> Unit,
    val openRevision: (Long) -> Unit,
)

/** What a comment box writes, the web's CommentTarget: a new thread at an anchor, a reply or an edit. */
sealed interface CommentTarget {
    val documentId: String

    /** A new thread; on the whole document when [anchor] is null. */
    data class New(override val documentId: String, val anchor: CommentAnchor?) : CommentTarget

    data class Reply(override val documentId: String, val threadId: String) : CommentTarget

    data class Edit(override val documentId: String, val threadId: String, val commentId: String) : CommentTarget
}

/** A box's unsent text: [busy] while it is on its way, [failed] when the server did not take it. */
data class CommentDraft(val body: String, val busy: Boolean = false, val failed: Boolean = false)

/**
 * The web's CommentDrafts: the unsent text of every comment box in one signed-in window, in memory only. Closing
 * the rail, changing the filter or opening another document keeps it, a failed send keeps it, a sent comment
 * removes only its own box, and another account never sees it.
 */
class CommentDrafts(private val scope: CoroutineScope) {
    private var owner: String? = null
    private var generation = 0

    // Copied on every change: a LinkedHashMap keeps the order drafts were started, as the web's Map does.
    private var entries by mutableStateOf<Map<CommentTarget, CommentDraft>>(emptyMap())
    private var editors by mutableStateOf<Map<Any, CommentTarget>>(emptyMap())

    /** Boxes with unsent text, in every document. */
    val count: Int get() = entries.size

    val bodies: List<String> get() = entries.values.map { it.body }

    operator fun get(target: CommentTarget): CommentDraft? = entries[target]

    /** Keeps [draft] for [target], or forgets the box when null. */
    fun change(target: CommentTarget, draft: CommentDraft?) {
        entries = LinkedHashMap(entries).apply { if (draft == null) remove(target) else put(target, draft) }
    }

    /** Marks a box as on screen until the returned call. The same box may show twice, in the rail and a drawer. */
    fun register(target: CommentTarget): () -> Unit {
        val token = Any()
        editors = editors + (token to target)
        return { editors = editors - token }
    }

    /** This document's drafts whose box is not on screen, in the order they were started. */
    fun parked(documentId: String): List<Pair<CommentTarget, CommentDraft>> {
        val shown = editors.values.toSet()
        return entries.filter { (target, _) -> target.documentId == documentId && target !in shown }.toList()
    }

    /**
     * Sends [body] outside the screen's lifetime, so closing the rail or leaving the document mid-send still
     * records the answer: the draft goes on success and stays marked failed otherwise.
     */
    fun send(target: CommentTarget, body: String, submit: suspend (String) -> Boolean) {
        val mine = generation
        change(target, CommentDraft(body, busy = true))
        scope.launch {
            var done = false
            try {
                done = submit(body)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                done = false
            } finally {
                // An answer for an account the window has left must not bring its text back.
                if (mine == generation) change(target, if (done) null else CommentDraft(body, failed = true))
            }
        }
    }

    /** Follows the window's account: another account starts empty, the same one keeps its drafts. */
    fun follow(account: String?) {
        if (account == owner) return
        owner = account
        generation++
        entries = emptyMap()
    }
}

/** The window's drafts; without one, as in a test of the rail alone, each box keeps its own text. */
val LocalCommentDrafts = staticCompositionLocalOf<CommentDrafts?> { null }

/**
 * The web's comment rail: the 열림/전체/분리됨 filter with counts, 문서에 댓글, fold and close, then the new
 * thread being written and the thread cards. The active card shows its reply box.
 */
@Composable
fun CommentRail(
    threads: List<ClientThread>?,
    loadError: String?,
    onRetry: () -> Unit,
    login: String,
    canComment: Boolean,
    canEdit: Boolean,
    filter: ThreadFilter,
    onFilter: (ThreadFilter) -> Unit,
    activeThreadId: String?,
    onActivate: (ClientThread) -> Unit,
    pending: PendingComment?,
    pendingQuote: String?,
    onDocumentComment: () -> Unit,
    onCancelPending: () -> Unit,
    onStart: suspend (String) -> Boolean,
    actions: ThreadActions,
    onCollapse: (() -> Unit)?,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Logins offered after @ in every comment box, the web's mentionCandidates. */
    mentionLogins: List<String> = emptyList(),
    /** The document the boxes write to, which keys their drafts. */
    documentId: String = "",
) {
    val web = LocalWebColors.current
    val all = threads.orEmpty()
    val visible = filterThreads(all, filter)
    val listState = rememberLazyListState()
    LaunchedEffect(activeThreadId, visible.size, pending) {
        val index = visible.indexOfFirst { it.id == activeThreadId }
        val offset = if (pending != null) 1 else 0
        if (pending != null) listState.animateScrollToItem(0)
        else if (index >= 0) listState.animateScrollToItem(index + offset)
    }
    Column(
        modifier
            // The rail scrolls on its own, like the web's side panel, so the folded top bar stays put.
            .then(LocalKeepTopBar.current)
            .background(web.paper)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp)
            .semantics { contentDescription = "댓글" },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WebSegmented(
                ThreadFilter.entries.map { it to "${it.label} ${filterThreads(all, it).size}" },
                filter,
                onFilter,
                modifier = Modifier.weight(1f),
                fill = true,
            )
            WebIconButton(AppIcons.Add, "문서에 댓글", onDocumentComment, enabled = canComment)
            if (onCollapse != null) WebIconButton(AppIcons.Sidebar, "댓글 접기", onCollapse)
            if (onClose != null) WebIconButton(AppIcons.Close, "댓글 닫기", onClose)
        }
        if (!canComment) MutedSmall("댓글 작성 권한이 없습니다. 입력 중인 댓글은 복사해 두세요.", Modifier.padding(top = 4.dp))
        if (loadError != null) {
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(loadError, color = web.danger, style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp), modifier = Modifier.weight(1f))
                WebButton("다시 시도", onRetry, small = true)
            }
        }
        if (threads != null && visible.isEmpty() && pending == null) {
            Text(
                when {
                    all.isEmpty() && canComment -> "댓글이 없습니다. 텍스트를 선택하고 댓글을 남기세요."
                    all.isEmpty() -> "아직 댓글이 없습니다."
                    filter == ThreadFilter.DETACHED -> "분리된 댓글이 없습니다."
                    else -> "열린 댓글이 없습니다."
                },
                color = web.muted,
                style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp),
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 20.dp, bottom = 8.dp),
            )
        }
        OtherDrafts(documentId, readOnly = !canComment)
        Box(Modifier.height(12.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (pending != null) {
                item(key = "pending") {
                    CardFrame(active = true, resolved = false, onClick = {}) {
                        QuoteHead(pendingQuote ?: "문서 전체", faint = pending.anchor !is CommentAnchor.Text, status = null)
                        val target = CommentTarget.New(documentId, pending.anchor)
                        key(target) {
                            CommentEditor(
                                target = target,
                                placeholder = "댓글을 남기세요. @로 멘션 (⌘Enter)",
                                submitLabel = "댓글",
                                enabled = canComment,
                                mentionLogins = mentionLogins,
                                onCancel = onCancelPending,
                                onSubmit = onStart,
                                autoFocus = true,
                            )
                        }
                    }
                }
            }
            items(visible, key = { it.id }) { thread ->
                ThreadCard(
                    thread = thread,
                    active = thread.id == activeThreadId,
                    login = login,
                    canComment = canComment,
                    canEdit = canEdit,
                    actions = actions,
                    mentionLogins = mentionLogins,
                    documentId = thread.documentId.ifBlank { documentId },
                    onActivate = { onActivate(thread) },
                )
            }
        }
    }
}

/** The text the head of a card shows, like the web's anchorLabel. */
fun anchorLabel(thread: ClientThread): String = when (thread.anchor.kind) {
    "document" -> if (thread.blockId == null && thread.quote == null) "문서 전체" else thread.quote?.lineSequence()?.firstOrNull() ?: "블록"
    "block" -> thread.anchor.quote?.lineSequence()?.firstOrNull() ?: thread.quote?.lineSequence()?.firstOrNull() ?: "블록"
    else -> thread.anchor.quote ?: thread.quote.orEmpty()
}

@Composable
private fun CardFrame(active: Boolean, resolved: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val web = LocalWebColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(GroupShape)
            .background(if (resolved) web.surface else web.paper)
            .border(1.dp, if (active) web.edge else web.line, GroupShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) { content() }
}

@Composable
private fun QuoteHead(quote: String, faint: Boolean, status: String?) {
    val web = LocalWebColors.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            quote,
            color = if (faint) web.muted else web.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp),
            modifier = Modifier
                .weight(1f)
                .background(web.mark)
                .drawBehind { drawRect(web.warn, size = size.copy(width = 3.dp.toPx())) }
                .padding(start = 11.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        )
        if (status != null) {
            WebBadge(
                threadStatusLabel(status),
                when (status) {
                    "answered" -> BadgeTone.AGENT
                    "resolved" -> BadgeTone.CONFIRMED
                    else -> BadgeTone.NEUTRAL
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreadCard(
    thread: ClientThread,
    active: Boolean,
    login: String,
    canComment: Boolean,
    canEdit: Boolean,
    actions: ThreadActions,
    mentionLogins: List<String>,
    documentId: String,
    onActivate: () -> Unit,
) {
    val web = LocalWebColors.current
    val resolved = thread.status == "resolved"
    val opener = thread.comments.firstOrNull()
    val ownThread = thread.own || (opener != null && !opener.agent && opener.authorLogin.ifBlank { opener.author } == login)
    val canResolve = !resolved && (canEdit || (canComment && ownThread))
    CardFrame(active = active, resolved = resolved, onClick = onActivate) {
        val textual = thread.anchor.kind == "text" || thread.anchor.kind == "cell"
        QuoteHead(anchorLabel(thread), faint = !textual, status = thread.status)
        if (thread.detached) {
            FlowRow(
                Modifier.padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                WebBadge("분리됨", BadgeTone.WARNING)
                MutedSmall("원래 위치의 글이 바뀌어 연결이 끊겼습니다.")
                WebButton("다른 위치에 다시 달기", { actions.startReanchor(thread) }, small = true, enabled = canComment)
            }
        }
        Collaboration(thread, login, canComment, canEdit, actions)
        thread.comments.forEachIndexed { index, comment ->
            CommentItem(
                comment = comment,
                first = index == 0,
                own = comment.own && !comment.agent,
                writable = canComment,
                actions = actions,
                mentionLogins = mentionLogins,
                target = CommentTarget.Edit(documentId, thread.id, comment.id),
            )
        }
        if (thread.linkedRevisions.isNotEmpty()) {
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                thread.linkedRevisions.forEach { revision ->
                    Text(
                        "rev $revision 변경 보기",
                        color = web.muted,
                        style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .border(1.dp, web.line, RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button) { actions.openRevision(revision) }
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                }
            }
        }
        if (active) {
            CommentEditor(
                target = CommentTarget.Reply(documentId, thread.id),
                placeholder = "답글 (⌘Enter)",
                submitLabel = "답글",
                enabled = canComment,
                mentionLogins = mentionLogins,
                onCancel = null,
                onSubmit = { body -> actions.reply(thread, body) },
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                canResolve -> WebButton("해결", { actions.resolve(thread) }, small = true, enabled = canComment)
                resolved -> WebButton("다시 열기", { actions.reopen(thread) }, small = true, enabled = canComment)
            }
            if (!active && thread.comments.size > 1) MutedSmall("댓글 ${thread.comments.size}개")
        }
    }
}

private val DEFAULT_REACTIONS = listOf("👍", "❤️", "🎉", "👀", "✅")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Collaboration(thread: ClientThread, login: String, canComment: Boolean, canEdit: Boolean, actions: ThreadActions) {
    val web = LocalWebColors.current
    var form by remember(thread.id) { mutableStateOf(false) }
    var before by remember(thread.id) { mutableStateOf(thread.anchor.quote.orEmpty()) }
    var after by remember(thread.id) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        thread.claim?.let { actor -> MutedSmall("처리 중 · @${actor.trimStart('@')}") }
        if (actions.react != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                (DEFAULT_REACTIONS + thread.reactions.map { it.emoji }).distinct().forEach { emoji ->
                    val reactions = thread.reactions.filter { it.emoji == emoji }
                    val mine = reactions.any { it.own || it.actor == login }
                    WebButton(
                        "$emoji ${reactions.size.takeIf { it > 0 } ?: ""}".trim(),
                        { actions.react.invoke(thread, emoji, !mine) },
                        small = true,
                        enabled = canComment,
                        kind = if (mine) ButtonKind.PRIMARY else ButtonKind.DEFAULT,
                        label = "$emoji 반응",
                    )
                }
            }
        }
        thread.suggestions.forEach { suggestion -> SuggestionView(suggestion, canEdit, actions) }
        if (canComment && thread.anchor.kind != "document" && actions.suggest != null) {
            Text(
                "수정 제안",
                color = web.action,
                style = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
                modifier = Modifier.clickable(role = Role.Button) {
                    if (!form) before = thread.anchor.quote.orEmpty()
                    form = !form
                },
            )
        }
        if (form && actions.suggest != null) {
            MutedSmall("현재 글")
            WebTextArea(before, { before = it }, placeholder = "")
            MutedSmall("바꿀 글")
            WebTextArea(after, { after = it }, placeholder = "")
            WebButton("제안 보내기", {
                busy = true
                scope.launch {
                    if (actions.suggest.invoke(thread, before, after)) form = false
                    busy = false
                }
            }, small = true, enabled = !busy && before.isNotBlank())
        }
    }
}

@Composable
private fun SuggestionView(suggestion: ClientSuggestion, canEdit: Boolean, actions: ThreadActions) {
    val web = LocalWebColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MutedSmall("수정 제안")
        Text(suggestion.before, color = web.danger, style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp, textDecoration = TextDecoration.LineThrough))
        Text(suggestion.after, color = web.ok, style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp, textDecoration = TextDecoration.Underline))
        when {
            suggestion.accepted == true -> MutedSmall("수락 · rev ${suggestion.revision ?: ""}".trim())
            suggestion.accepted == false -> MutedSmall("거절")
            canEdit && actions.decide != null -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                WebButton("수락", { actions.decide.invoke(suggestion.commentId, true) }, small = true)
                WebButton("거절", { actions.decide.invoke(suggestion.commentId, false) }, small = true)
            }
            else -> MutedSmall("편집자 검토 대기")
        }
    }
}

@Composable
private fun CommentItem(
    comment: ClientComment,
    first: Boolean,
    own: Boolean,
    writable: Boolean,
    actions: ThreadActions,
    mentionLogins: List<String>,
    target: CommentTarget,
) {
    val web = LocalWebColors.current
    var editing by remember(comment.id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind { if (!first) drawLine(web.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
            .padding(vertical = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (comment.agent) {
                // Like the web: the agent's name, then the host and the person it wrote for.
                val credit = agentCredit(comment.author, comment.authorLogin)
                ActorChip(comment.authorLogin, Modifier.weight(1f), agent = credit.label, delegation = credit.delegation)
            } else {
                ActorChip(comment.authorLogin.ifBlank { comment.author }.ifBlank { "알 수 없음" }, Modifier.weight(1f))
            }
            Text(
                relativeTime(comment.createdAt) + if (comment.editedAt != null && !comment.deleted) " · 수정됨" else "",
                color = web.muted,
                style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp),
            )
        }
        when {
            comment.deleted -> Text("삭제된 댓글", color = web.muted, style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp, fontStyle = FontStyle.Italic))
            editing -> CommentEditor(
                target = target,
                placeholder = "댓글 수정",
                submitLabel = "저장",
                enabled = writable,
                mentionLogins = mentionLogins,
                initial = comment.body,
                autoFocus = true,
                onCancel = { editing = false },
                onSubmit = { body ->
                    val done = actions.editComment(comment, body)
                    if (done) editing = false
                    done
                },
            )
            else -> Text(comment.body, color = web.ink, style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp))
        }
        if (own && !editing && !comment.deleted) {
            Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinkButton("수정", writable) { editing = true }
                LinkButton("삭제", writable) { confirmDelete = true }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "댓글 삭제",
            body = "이 댓글을 삭제할까요?",
            confirm = "삭제",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                actions.deleteComment(comment)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun LinkButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val web = LocalWebColors.current
    Text(
        text,
        color = if (enabled) web.action else web.muted,
        style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    )
}

/** The web's .textarea: edge border, 6 radius, 6/10 padding, 14px. */
@Composable
fun WebTextArea(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, enabled: Boolean = true, minHeight: Int = 56) {
    val web = LocalWebColors.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        textStyle = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp, color = web.ink),
        cursorBrush = SolidColor(web.ink),
        modifier = textAreaFrame(modifier, minHeight, web.paper, web.edge),
        decorationBox = { inner -> TextAreaDecoration(value.isEmpty(), placeholder, inner) },
    )
}

/** [WebTextArea] that also reports the cursor, for the comment box's @ mentions. */
@Composable
fun WebTextArea(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    minHeight: Int = 56,
) {
    val web = LocalWebColors.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        readOnly = readOnly,
        textStyle = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp, color = web.ink),
        cursorBrush = SolidColor(web.ink),
        modifier = textAreaFrame(modifier, minHeight, web.paper, web.edge).semantics { contentDescription = placeholder },
        decorationBox = { inner -> TextAreaDecoration(value.text.isEmpty(), placeholder, inner) },
    )
}

private fun textAreaFrame(modifier: Modifier, minHeight: Int, paper: Color, edge: Color): Modifier = modifier
    .fillMaxWidth()
    .heightIn(min = minHeight.dp)
    .clip(ControlShape)
    .background(paper)
    .border(1.dp, edge, ControlShape)
    .padding(horizontal = 10.dp, vertical = 6.dp)

@Composable
private fun TextAreaDecoration(empty: Boolean, placeholder: String, inner: @Composable () -> Unit) {
    Box {
        if (empty) Text(placeholder, color = LocalWebColors.current.muted, style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp))
        inner()
    }
}

/** The web's filterMentionLogins: logins that start with the query, ignoring case, at most 8. */
fun filterMentionLogins(logins: List<String>, query: String): List<String> =
    logins.filter { it.startsWith(query, ignoreCase = true) }.take(8)

/** An @mention being typed at the cursor: [from] is the @, [to] the end of the word it replaces. */
data class MentionQuery(val from: Int, val to: Int, val query: String)

// \z instead of $: on the JVM $ also matches before a final line break, which the web's regex does not.
// The space class spells out JavaScript's \s, which also counts no-break and full-width spaces.
private val MENTION_BEFORE =
    Regex("""(?:^|[\s\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF])@([a-zA-Z0-9-]*)\z""")
private val MENTION_AFTER = Regex("""^[a-zA-Z0-9-]*""")

/** The web's mentionAtCursor: an @ at the start or after a space, then login characters up to the cursor. */
fun mentionAtCursor(body: String, start: Int, end: Int): MentionQuery? {
    if (start != end || start !in 0..body.length) return null
    val query = MENTION_BEFORE.find(body.substring(0, start))?.groupValues?.get(1) ?: return null
    val suffix = MENTION_AFTER.find(body.substring(start))?.value.orEmpty()
    return MentionQuery(start - query.length - 1, start + suffix.length, query)
}

/** The body with [login] in place of the @mention being typed, and the cursor right after it and a space. */
fun insertMention(body: String, mention: MentionQuery, login: String): TextFieldValue {
    val inserted = "@$login "
    return TextFieldValue(body.substring(0, mention.from) + inserted + body.substring(mention.to), TextRange(mention.from + inserted.length))
}

/**
 * The web's CommentEditor: a textarea that sends on Cmd+Enter or the button, with the @ mention list under it.
 * While the list is open, Up and Down move the highlight, Enter or Tab inserts it and Esc closes the list;
 * otherwise Esc cancels a box whose text is unchanged. The text lives in the window's [CommentDrafts] under
 * [target], so it outlives the box; a failed send keeps it and says so, and 취소 throws it away.
 */
@Composable
private fun CommentEditor(
    target: CommentTarget,
    placeholder: String,
    submitLabel: String,
    enabled: Boolean,
    mentionLogins: List<String>,
    onCancel: (() -> Unit)?,
    onSubmit: suspend (String) -> Boolean,
    initial: String = "",
    autoFocus: Boolean = false,
) {
    val web = LocalWebColors.current
    val scope = rememberCoroutineScope()
    val shared = LocalCommentDrafts.current
    val drafts = shared ?: remember { CommentDrafts(scope) }
    DisposableEffect(drafts, target) {
        val release = drafts.register(target)
        onDispose(release)
    }
    val draft = drafts[target] ?: CommentDraft(initial)
    val busy = draft.busy
    var field by remember(target) { mutableStateOf(TextFieldValue(draft.body, TextRange(draft.body.length))) }
    // The draft is the text; the field only adds the cursor, and starts over at the end when the text changed elsewhere.
    val value = if (field.text == draft.body) field else TextFieldValue(draft.body, TextRange(draft.body.length))
    var focused by remember { mutableStateOf(false) }
    var mention by remember { mutableStateOf<MentionQuery?>(null) }
    var index by remember { mutableIntStateOf(0) }
    // A box that opens with text, an edit or a kept draft, waits for typing or a cursor move before offering
    // @ names, so the list does not cover it the moment it opens.
    var quiet by remember(target) { mutableStateOf(draft.body.isNotEmpty()) }
    val focus = remember { FocusRequester() }
    val writable = enabled && !busy
    val candidates = mention?.let { filterMentionLogins(mentionLogins, it.query) }.orEmpty()
    val selected = index.coerceIn(0, maxOf(candidates.size - 1, 0))

    LaunchedEffect(Unit) { if (autoFocus && enabled) runCatching { focus.requestFocus() } }

    fun updateMention(next: TextFieldValue) {
        mention = if (writable && focused) mentionAtCursor(next.text, next.selection.min, next.selection.max) else null
        index = 0
    }

    fun setBody(next: String) {
        // Like the web, a box back at its first text has nothing to keep.
        drafts.change(target, if (next == initial) null else CommentDraft(next))
    }

    fun choose(login: String) {
        val open = mention ?: return
        val next = insertMention(value.text, open, login)
        field = next
        setBody(next.text)
        mention = null
    }

    fun send() {
        if (value.text.isBlank() || !writable) return
        mention = null
        drafts.send(target, value.text) { body -> onSubmit(body.trim()) }
    }

    fun cancel() {
        if (!writable) return
        drafts.change(target, null)
        onCancel?.invoke()
    }

    fun key(event: KeyEvent): Boolean {
        // Keys that finish an IME composition belong to the input method, like the web's isComposing check.
        if (event.type != KeyEventType.KeyDown || !writable || value.composition != null) return false
        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (mention != null && (enter || event.key in MENTION_KEYS)) {
            when (event.key) {
                Key.Escape -> mention = null
                Key.DirectionDown, Key.DirectionUp -> if (candidates.isNotEmpty()) {
                    val step = if (event.key == Key.DirectionDown) 1 else -1
                    index = (selected + step + candidates.size) % candidates.size
                }
                else -> candidates.getOrNull(selected)?.let(::choose)
            }
            return true
        }
        if (enter && (event.isMetaPressed || event.isCtrlPressed)) {
            send()
            return true
        }
        if (event.key == Key.Escape && onCancel != null && value.text == initial) {
            cancel()
            return true
        }
        return false
    }

    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WebTextArea(
            value,
            { next ->
                if (writable) {
                    field = next
                    if (next.text != draft.body) setBody(next.text)
                    quiet = false
                    updateMention(next)
                }
            },
            placeholder,
            // Read-only rather than disabled without permission, so the text can still be selected and copied.
            readOnly = !writable,
            modifier = Modifier
                .focusRequester(focus)
                .onFocusChanged { state ->
                    focused = state.isFocused
                    when {
                        !state.isFocused -> mention = null
                        quiet -> quiet = false
                        else -> updateMention(value)
                    }
                }
                .onPreviewKeyEvent(::key),
        )
        if (writable && mention != null) {
            MentionList(candidates, selected, onHover = { index = it }, onChoose = ::choose)
        }
        if (draft.failed) {
            Text(
                "댓글이 저장되지 않았습니다. 입력은 남아 있습니다. 연결과 권한을 확인한 뒤 다시 제출하세요.",
                color = web.danger,
                style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
            if (onCancel != null) WebButton("취소", ::cancel, small = true, kind = ButtonKind.GHOST, enabled = writable)
            WebButton(submitLabel, ::send, small = true, kind = ButtonKind.PRIMARY, enabled = writable && value.text.isNotBlank())
        }
    }
}

/** A kept draft shown read-only; the cursor and selection still move, so part of it can be copied. */
@Composable
private fun ParkedText(body: String, label: String) {
    var value by remember(body) { mutableStateOf(TextFieldValue(body)) }
    WebTextArea(value, { next -> if (next.text == body) value = next }, label, readOnly = true)
}

/**
 * The web's OtherCommentDrafts: this document's unsent comments whose box is closed, for example after the
 * thread was deselected or the rail closed. Each can be read, copied or, after a confirmation, thrown away.
 */
@Composable
private fun OtherDrafts(documentId: String, readOnly: Boolean) {
    val drafts = LocalCommentDrafts.current ?: return
    val parked = drafts.parked(documentId)
    if (parked.isEmpty()) return
    val web = LocalWebColors.current
    var open by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Pair<Int, CommentTarget>?>(null) }
    @Suppress("DEPRECATION") // LocalClipboardManager is the only plain-text clipboard in common code.
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            (if (open) "▼ " else "▶ ") + "다른 위치에 작성 중인 댓글 ${parked.size}개",
            color = web.ink,
            style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp),
            modifier = Modifier.clickable(role = Role.Button) { open = !open }.padding(vertical = 2.dp),
        )
        if (open) {
            MutedSmall("원래 위치나 스레드를 다시 열면 이어 쓸 수 있습니다. 창을 닫기 전에 필요한 입력을 복사하세요.")
            parked.forEachIndexed { position, (target, draft) ->
                val label = "보관한 댓글 ${position + 1}"
                ParkedText(draft.body, label)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WebButton("복사", { clipboard.setText(AnnotatedString(draft.body)) }, small = true, label = "$label 복사")
                    WebButton(
                        "초안 삭제",
                        { deleting = position to target },
                        small = true,
                        enabled = !readOnly && !draft.busy,
                        label = "$label 초안 삭제",
                    )
                }
            }
        }
    }
    deleting?.let { (position, target) ->
        ConfirmDialog(
            title = "초안 삭제",
            body = "보관한 댓글 ${position + 1}의 초안을 지울까요?",
            confirm = "삭제",
            destructive = true,
            onConfirm = {
                deleting = null
                drafts.change(target, null)
            },
            onDismiss = { deleting = null },
        )
    }
}

private val MENTION_KEYS = setOf(Key.DirectionDown, Key.DirectionUp, Key.Tab, Key.Escape)

/**
 * The web's `.comment-mentions` listbox: "@login" rows, the highlighted one washed, 결과 없음 when nothing
 * matches. Rows never take focus, so choosing one leaves the cursor in the comment box.
 */
@Composable
private fun MentionList(candidates: List<String>, selected: Int, onHover: (Int) -> Unit, onChoose: (String) -> Unit) {
    val web = LocalWebColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 240.dp)
            .clip(GroupShape)
            .background(web.paper)
            .border(1.dp, web.line, GroupShape)
            .verticalScroll(rememberScrollState())
            .padding(4.dp)
            .semantics { contentDescription = "멘션" },
    ) {
        if (candidates.isEmpty()) {
            Text("결과 없음", color = web.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp), modifier = Modifier.padding(4.dp))
        }
        candidates.forEachIndexed { position, login ->
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            LaunchedEffect(hovered) { if (hovered) onHover(position) }
            Text(
                "@$login",
                color = web.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ControlShape)
                    .background(if (position == selected) web.wash else Color.Transparent)
                    .hoverable(interaction)
                    .focusProperties { canFocus = false }
                    .clickable(interactionSource = interaction, indication = null, role = Role.Button) { onChoose(login) }
                    .semantics { this.selected = position == selected }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

package xyz.robinjoon.agentdocs.client.ui.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.ClientNotification
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.MeasureDocument
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.BadgeTone
import xyz.robinjoon.agentdocs.client.ui.common.Load
import xyz.robinjoon.agentdocs.client.ui.common.WebBadge
import xyz.robinjoon.agentdocs.client.ui.common.WebButton
import xyz.robinjoon.agentdocs.client.ui.common.WebEmptyState
import xyz.robinjoon.agentdocs.client.ui.common.WebErrorBox
import xyz.robinjoon.agentdocs.client.ui.common.WebList
import xyz.robinjoon.agentdocs.client.ui.common.WebLoading
import xyz.robinjoon.agentdocs.client.ui.common.WebPage
import xyz.robinjoon.agentdocs.client.ui.common.WebSegmented
import xyz.robinjoon.agentdocs.client.ui.common.relativeTime
import xyz.robinjoon.agentdocs.client.ui.common.rememberLoad
import xyz.robinjoon.agentdocs.client.ui.common.userMessage
import xyz.robinjoon.agentdocs.client.ui.common.ActorChip
import xyz.robinjoon.agentdocs.client.ui.space.agentCredit
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

/** The web's INBOX_KIND_LABEL; an unknown kind from a newer server shows as 알림. */
fun inboxKindLabel(kind: String): String = when (kind) {
    "mention" -> "멘션"
    "reply" -> "내 스레드에 답글"
    "assigned_comment" -> "담당 문서에 새 댓글"
    else -> "알림"
}

/**
 * S-06 in the web's narrow page: 안 읽음 or 전체 with 모두 읽음 beside the title, then one bordered list of
 * mentions, replies to my threads and comments on documents assigned to me. Opening one marks it read and
 * goes to its document and thread.
 */
@Composable
fun InboxScreen(state: AppState) {
    var unreadOnly by rememberSaveable { mutableStateOf(true) }
    val items = rememberLoad(state.session, unreadOnly) { state.store.inbox(unreadOnly) }
    val hasUnread = items.value?.any { !it.read } == true

    fun open(item: ClientNotification) {
        state.launch {
            if (!item.read) {
                try {
                    state.store.markRead(item.id)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    state.message(e.userMessage())
                    return@launch
                }
            }
            state.refreshUnread()
            val summary = state.documents[item.space]?.firstOrNull { it.id == item.documentId }
            state.navigate(
                if (summary != null) state.documentRoute(summary, item.threadId)
                else Route.Document(item.documentId, threadId = item.threadId),
            )
        }
    }

    WebPage(
        title = "인박스",
        maxWidth = MeasureDocument,
        actions = {
            WebSegmented(
                options = listOf(true to "안 읽음", false to "전체"),
                selected = unreadOnly,
                onSelect = { unreadOnly = it },
                modifier = Modifier.semantics { contentDescription = "표시할 알림" },
            )
            WebButton(
                "모두 읽음",
                {
                    state.launch {
                        try {
                            state.store.markAllRead()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            state.message(e.userMessage())
                            return@launch
                        }
                        state.refreshUnread()
                        items.reload()
                    }
                },
                small = true,
                enabled = hasUnread && !state.isLocal,
            )
        },
    ) {
        when (val current = items.state) {
            Load.Loading -> WebLoading()
            is Load.Failed -> WebErrorBox(current.error.userMessage(), onRetry = items::reload)
            is Load.Ready -> when {
                // The web has no device-only mode; the local sample says why the list stays empty.
                state.isLocal -> WebEmptyState("로컬 샘플에는 알림이 없습니다", "서버에 로그인하면 멘션과 답글 알림을 받습니다.")
                current.value.isEmpty() -> WebEmptyState(
                    if (unreadOnly) "읽지 않은 알림이 없습니다" else "알림이 없습니다",
                    "멘션, 내 스레드의 답글, 담당 문서의 새 댓글이 여기에 모입니다.",
                )
                else -> WebList {
                    current.value.forEachIndexed { index, item ->
                        InboxRow(state, item, last = index == current.value.lastIndex) { open(item) }
                    }
                }
            }
        }
    }
}

/** The web's `.inbox-row`: focus dot when unread, kind badge, actor and time, "space · title", two-line excerpt. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InboxRow(state: AppState, item: ClientNotification, last: Boolean, onOpen: () -> Unit) {
    val web = LocalWebColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val unread = !item.read
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (hovered) web.wash else Color.Transparent)
            .hoverable(interaction)
            .clickable(role = Role.Button, interactionSource = interaction, indication = null, onClick = onOpen)
            .drawBehind {
                if (!last) drawLine(web.line, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx())
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 8.dp)
                .size(8.dp)
                .background(if (unread) web.focus else Color.Transparent, CircleShape)
                .semantics { if (unread) contentDescription = "안 읽음" },
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                WebBadge(inboxKindLabel(item.kind), BadgeTone.NEUTRAL)
                // ActorChip loads people's pictures through the shell's per-account loader, so tests stay offline.
                val agent = item.actorAgent
                if (agent != null) {
                    val credit = agentCredit(agent, item.actorLogin)
                    ActorChip(item.actorLogin, agent = credit.label, delegation = credit.delegation)
                } else {
                    ActorChip(item.actorLogin.ifBlank { item.actor })
                }
                Spacer(Modifier.weight(1f))
                Text(relativeTime(item.createdAt), color = web.muted, style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp))
            }
            Text(
                buildAnnotatedString {
                    append(state.space(item.space)?.name ?: item.space)
                    append(" · ")
                    withStyle(SpanStyle(fontWeight = FontWeight.W700)) { append(item.title.ifBlank { "제목 없음" }) }
                },
                color = web.muted,
                style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp),
            )
            if (item.body.isNotBlank()) {
                Text(
                    item.body,
                    color = if (unread) web.ink else web.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 16.sp, lineHeight = 27.2.sp),
                )
            }
        }
    }
}

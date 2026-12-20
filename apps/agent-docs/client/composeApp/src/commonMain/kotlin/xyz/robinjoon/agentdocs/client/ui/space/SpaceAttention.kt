package xyz.robinjoon.agentdocs.client.ui.space

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.*

internal fun openGroups(docs: List<ClientSummary>, threads: List<ClientThread>): List<Pair<ClientSummary, List<ClientThread>>> {
    val groups = threads.filterNot { it.status == "resolved" }.groupBy { it.documentId }
    return docs.mapNotNull { doc -> groups[doc.id]?.let { doc to it } }
}

@Composable
internal fun OpenComments(state: AppState, space: ClientSpace, docs: List<ClientSummary>) {
    val loaded = rememberLoad(state.session, space.id, docs) {
        val threads = if (state.isLocal) {
            docs.flatMap { doc -> state.store.threads(doc.id).map { it.copy(documentId = doc.id) } }
        } else state.store.spaceThreads(space.id)
        openGroups(docs, threads)
    }
    WebSectionTitle("열린 댓글")
    LoadContent(loaded) { groups ->
        if (groups.isEmpty()) MutedSmall("열린 댓글이 없습니다.", Modifier.heightIn(min = 22.dp))
        else WebList {
            groups.forEachIndexed { index, (doc, threads) ->
                WebListRow(last = index == groups.lastIndex) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(doc.title.ifEmpty { doc.path },
                                Modifier.weight(1f).clickable { state.navigate(state.documentRoute(doc)) },
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            WebBadge("열린 댓글 ${threads.size}", BadgeTone.NEUTRAL)
                        }
                        threads.take(3).forEach { thread ->
                            val first = thread.comments.firstOrNull()
                            val text = if (first?.deleted == true) "삭제된 댓글" else first?.body ?: "댓글"
                            Row(
                                Modifier.fillMaxWidth().clickable { state.navigate(state.documentRoute(doc, thread.id)) }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(AppIcons.Comment, null, Modifier.size(13.dp), tint = LocalWebColors.current.muted)
                                MutedSmall(text, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(32.dp))
}

@Composable
internal fun SpaceTrash(state: AppState, slug: String) {
    var expanded by remember { mutableStateOf(false) }
    WebButton("휴지통", { expanded = !expanded }, kind = ButtonKind.GHOST, icon = AppIcons.Trash)
    if (expanded) {
        val trash = rememberLoad(slug, state.session) { state.store.documents(slug, trashed = true) }
        var failure by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        failure?.let { ErrorBox(it, null) }
        LoadContent(trash) { entries ->
            if (entries.isEmpty()) MutedSmall("휴지통이 비어 있습니다.")
            else WebList {
                entries.forEachIndexed { index, doc ->
                    WebListRow(last = index == entries.lastIndex) {
                        Column(Modifier.weight(1f)) {
                            Text(doc.title.ifEmpty { doc.path }, fontSize = 15.sp)
                            MutedSmall("${doc.path} · 삭제 ${relativeTime(doc.updatedAt)}")
                        }
                        WebButton("복원", {
                            busy = true
                            failure = null
                            state.launch {
                                try {
                                    state.store.untrash(doc.id)
                                    state.refreshDocuments(slug)
                                    trash.reload()
                                    state.message("'${doc.title}' 문서를 복원했습니다")
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    failure = e.userMessage()
                                } finally {
                                    busy = false
                                }
                            }
                        }, small = true, enabled = !busy)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(32.dp))
}

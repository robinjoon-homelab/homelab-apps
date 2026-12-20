package xyz.robinjoon.agentdocs.client.ui.space

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.*

private val kinds = linkedMapOf(
    "" to "모든 종류",
    "document.created" to "문서 생성",
    "document.revised" to "문서 수정",
    "document.revision_confirmed" to "문서 리비전 확정",
    "document.transferred" to "문서 이사",
    "document.trashed" to "휴지통으로 이동",
    "document.untrashed" to "휴지통에서 복원",
    "document.purged" to "문서 영구 삭제",
    "thread.opened" to "댓글 스레드 열기",
    "comment.added" to "댓글 추가",
    "comment.edited" to "댓글 수정",
    "comment.deleted" to "댓글 삭제",
    "thread.status" to "스레드 상태 변경",
    "thread.moved" to "스레드 위치 변경",
    "thread.linked" to "스레드에 리비전 연결",
    "thread.reaction" to "스레드 반응 변경",
    "thread.claim" to "스레드 점유 변경",
    "thread.suggest" to "수정 제안",
    "thread.suggestion.decide" to "수정 제안 처리",
    "asset.uploaded" to "첨부 업로드",
    "space.created" to "스페이스 생성",
    "space.changed" to "스페이스 설정 변경",
)
private val actors = mapOf("" to "모든 주체", "human" to "사람", "agent" to "에이전트", "system" to "시스템")
private val periods = mapOf(0 to "전체 기간", 24 to "최근 24시간", 168 to "최근 7일", 720 to "최근 30일")

internal data class ActivityFilters(val kind: String = "", val actor: String = "", val hours: Int = 0) {
    val active get() = kind.isNotEmpty() || actor.isNotEmpty() || hours != 0
    fun since(now: Instant) = if (hours == 0) null else (now - hours.hours).toString()
}

internal fun activityRoute(entry: ClientActivity, docs: List<ClientSummary>): Route? {
    val id = entry.documentId ?: return null
    if (entry.threadId != null) return Route.Document(id, entry.threadId)
    if (entry.revision != null) return Route.History(id, entry.revision)
    val flow = docs.find { it.id == id && it.type == "flow" }
    return if (flow == null) Route.Document(id) else Route.Feature("flow", flow.space, id)
}

@Composable
internal fun SpaceActivity(state: AppState, slug: String, docs: List<ClientSummary>) {
    var filters by remember(slug) { mutableStateOf(ActivityFilters()) }
    val selected = filters
    val activity = rememberLoad(slug, state.session, selected) {
        state.store.activity(slug, selected.kind.ifEmpty { null }, selected.actor.ifEmpty { null },
            selected.since(Clock.System.now()), limit = 20)
    }
    WebSectionTitle("최근 활동")
    ActivityControls(filters) { filters = it }
    LoadContent(activity) { entries ->
        if (entries.isEmpty()) MutedSmall(if (filters.active) "선택한 조건에 맞는 활동이 없습니다." else "최근 활동이 없습니다.")
        else WebList {
            entries.forEachIndexed { index, entry ->
                val route = activityRoute(entry, state.documents[slug] ?: docs)
                WebListRow(last = index == entries.lastIndex, onClick = route?.let { { state.navigate(it) } }) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (entry.actorKind == "system") {
                                Icon(AppIcons.Settings, null, Modifier.size(16.dp))
                                MutedSmall("시스템", Modifier.weight(1f).padding(start = 6.dp))
                            } else SpaceActor(state, entry.actor, entry.actorLogin, entry.actorKind == "agent", Modifier.weight(1f))
                            MutedSmall(relativeTime(entry.at))
                        }
                        Text(buildAnnotatedString {
                            entry.documentTitle?.let { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$it ") } }
                            append(entry.summary)
                        }, modifier = Modifier.heightIn(min = 23.dp), fontSize = 14.sp, lineHeight = 22.4.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ActivityControls(filters: ActivityFilters, change: (ActivityFilters) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.Bottom,
    ) {
        ActivitySelect("활동 종류", kinds, filters.kind, Modifier.widthIn(min = 115.dp).weight(1f)) { change(filters.copy(kind = it)) }
        ActivitySelect("작업 주체", actors, filters.actor, Modifier.widthIn(min = 115.dp).weight(1f)) { change(filters.copy(actor = it)) }
        ActivitySelect("작업 시기", periods, filters.hours, Modifier.widthIn(min = 115.dp).weight(1f)) { change(filters.copy(hours = it)) }
        WebButton("초기화", { change(ActivityFilters()) }, enabled = filters.active)
    }
}

@Composable
private fun <T> ActivitySelect(label: String, items: Map<T, String>, selected: T, modifier: Modifier, choose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MutedSmall(label)
        Box {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 36.dp).border(1.dp, LocalWebColors.current.edge, ControlShape)
                    .clickable { open = true }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(items.getValue(selected), Modifier.weight(1f), fontSize = 14.sp)
                Text("⌄", color = LocalWebColors.current.muted)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                items.forEach { (key, value) ->
                    DropdownMenuItem(text = { Text(value) }, onClick = {
                        choose(key)
                        open = false
                    })
                }
            }
        }
    }
}

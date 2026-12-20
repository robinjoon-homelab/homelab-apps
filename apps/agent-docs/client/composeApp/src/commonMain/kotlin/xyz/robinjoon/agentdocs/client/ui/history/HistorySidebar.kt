package xyz.robinjoon.agentdocs.client.ui.history

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.*
import kotlin.time.Instant

@Composable
internal fun HistoryCheck(label: String, checked: Boolean, enabled: Boolean = true, toggle: () -> Unit) {
    val web = LocalWebColors.current
    Row(Modifier.toggleable(checked, enabled, role = Role.Checkbox) { toggle() },
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(13.dp).background(if (checked) web.action else web.surface, RoundedCornerShape(2.dp))
            .border(1.dp, web.edge, RoundedCornerShape(2.dp))) {
            if (checked) Icon(AppIcons.Check, null, tint = web.onAction)
        }
        Text(label, color = if (enabled) web.ink else web.muted, fontSize = 13.sp)
    }
}

@Composable
internal fun HistorySidebar(
    revisions: LoadHandle<Pair<List<ClientRevision>, Long>>, period: HistoryPeriod, update: (HistoryPeriod) -> Unit,
    current: Long, pair: List<Long>?, selected: Long?, threads: List<ClientThread>,
    toggle: () -> Unit, select: (Long) -> Unit, thread: (String) -> Unit,
) {
    val web = LocalWebColors.current
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 33.dp), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        WebSegmented(listOf(null to "전체", "human" to "사람", "agent" to "에이전트"), period.actor, { update(period.copy(actor = it)) }, Modifier.heightIn(min = 33.dp))
        HistoryCheck("두 개 비교", pair != null, toggle = toggle)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        DateField("시작일", period.start, "", period.end) { update(period.copy(start = it)) }
        MutedSmall("~")
        DateField("종료일", period.end, period.start, "") { update(period.copy(end = it)) }
    }
    if (period.start.isNotEmpty() || period.end.isNotEmpty()) {
        WebButton("전체 기간", { update(HistoryPeriod(period.actor)) }, kind = ButtonKind.GHOST, small = true)
    }
    LoadContent(revisions) { (items, _) ->
        if (items.isEmpty()) MutedSmall("해당하는 리비전이 없습니다.")
        else WebList {
            items.forEachIndexed { index, revision ->
                val n = revision.revision
                val picked = pair?.contains(n) ?: (selected == n)
                if (index > 0) HorizontalDivider(color = web.line)
                Column(Modifier.fillMaxWidth().background(if (picked) web.wash else web.paper)) {
                    Row(Modifier.fillMaxWidth().clickable { select(n) }.semantics { this.selected = picked }.padding(12.dp, 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (pair != null) Text(if (picked) "☑" else "☐")
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                                RevisionActor(revision)
                                MutedSmall(relativeTime(revision.createdAt))
                            }
                            Text(buildAnnotatedString {
                                revision.name?.let { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$it · ") } }
                                append(revision.summary.ifEmpty { "변경" })
                            }, fontSize = 14.sp, lineHeight = 22.4.sp, style = MaterialTheme.typography.bodyMedium.copy(
                                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                            val source = when (revision.source) {
                                "web" -> "웹"
                                "system" -> "자동"
                                else -> revision.source.uppercase()
                            }
                            MutedSmall(listOfNotNull("rev $n", source.ifBlank { null }, "현재".takeIf { n == current }).joinToString(" · "), Modifier.heightIn(min = 21.dp))
                        }
                    }
                    RevisionLinks(revision)
                    if (revision.threadIds.isNotEmpty()) FlowRow(Modifier.padding(start = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        revision.threadIds.forEach { id ->
                            val entry = threads.find { it.id == id }
                            val title = entry?.quote ?: entry?.comments?.firstOrNull()?.body ?: "스레드"
                            WebButton(if (title.length > 24) title.take(23) + "…" else title, { thread(id) }, small = true, icon = AppIcons.Comment)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RevisionActor(revision: ClientRevision) {
    if (!revision.agent) {
        ActorChip(revision.author)
        return
    }
    val name = revision.author
    val named = Regex("""(.+) \(([a-zA-Z0-9.-]+\.[a-zA-Z0-9-]+)\)""").matchEntire(name)
    val host = named?.groupValues?.get(2) ?: name.takeIf { it.matches(Regex("""[a-zA-Z0-9.-]+\.[a-zA-Z0-9-]+""")) }
    val label = named?.groupValues?.get(1) ?: when {
        host == null -> name
        "chatgpt" in host || "openai" in host -> "Codex"
        "claude" in host || "anthropic" in host -> "Claude"
        else -> name
    }
    val delegation = listOfNotNull(
        host?.takeIf { it != label },
        revision.actorLogin.takeIf { it.isNotBlank() }?.let { "@$it 위임" },
    ).joinToString(" · ").ifBlank { null }
    ActorChip(revision.actorLogin, agent = label, delegation = delegation)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowScope.DateField(label: String, value: String, min: String, max: String, set: (String) -> Unit) {
    val web = LocalWebColors.current
    var open by remember { mutableStateOf(false) }
    Row(Modifier.weight(1f).height(31.dp).border(1.dp, web.edge, RoundedCornerShape(6.dp))
        .clickable { open = true }.semantics { contentDescription = label }.padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(value.ifEmpty { "연도. 월. 일." }, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1)
        Canvas(Modifier.size(12.dp)) {
            drawRoundRect(web.ink, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            drawLine(web.ink, androidx.compose.ui.geometry.Offset(0f, size.height * .28f),
                androidx.compose.ui.geometry.Offset(size.width, size.height * .28f), 2.dp.toPx())
        }
    }
    if (open) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = value.takeIf { it.isNotEmpty() }
            ?.let { Instant.parse("${it}T00:00:00Z").toEpochMilliseconds() })
        val date = picker.selectedDateMillis?.let { Instant.fromEpochMilliseconds(it).toString().take(10) }
        DatePickerDialog(onDismissRequest = { open = false }, confirmButton = {
            WebButton("확인", { date?.let(set); open = false },
                enabled = date != null && date >= min && (max.isEmpty() || date <= max))
        }, dismissButton = {
            WebButton("지우기", { set(""); open = false })
            WebButton("취소", { open = false })
        }) { DatePicker(picker) }
    }
}

@Composable
private fun RevisionLinks(revision: ClientRevision) {
    val handler = LocalUriHandler.current
    if (revision.codeLinks.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        revision.codeLinks.forEach { url ->
            val ref = url.substringAfter("https://github.com/")
            val label = if ("/commit/" in ref) ref.substringBefore("/commit/") + "@" + ref.substringAfter("/commit/").take(7)
                else ref.replace("/pull/", "#")
            Text(label, Modifier.clickable { handler.openUri(url) }, color = LocalWebColors.current.action)
        }
    }
}

@Composable
internal fun RevisionMetadata(state: AppState, id: String, revision: ClientRevision, editable: Boolean, reload: () -> Unit) {
    val web = LocalWebColors.current
    val scope = rememberCoroutineScope()
    val name = rememberTextFieldState(revision.name.orEmpty())
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun save() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                state.store.nameRevision(id, revision.revision, name.text.toString())
                reload()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                error = e.userMessage()
            } finally {
                busy = false
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        if (editable) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.Bottom) {
            Column(Modifier.width(247.dp)) {
                Text("리비전 이름", Modifier.heightIn(min = 24.dp).padding(top = 2.dp), fontSize = 15.sp, lineHeight = 24.sp)
                BasicTextField(name, Modifier.fillMaxWidth().height(36.dp)
                    .border(1.dp, web.edge, RoundedCornerShape(6.dp)).padding(8.dp).semantics { contentDescription = "리비전 이름" },
                    lineLimits = TextFieldLineLimits.SingleLine, enabled = !busy, cursorBrush = SolidColor(web.ink),
                    inputTransformation = InputTransformation.maxLengthTrim(100), onKeyboardAction = { save() },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = web.ink))
            }
            WebButton("이름 저장", ::save, small = true, enabled = !busy)
            MutedSmall("비우면 이름이 제거됩니다.")
        } else revision.name?.let { Text(it, fontWeight = FontWeight.Bold) }
        RevisionLinks(revision)
        revision.importTool?.let { MutedSmall("가져온 곳: $it · ${revision.originalPath.orEmpty()}") }
        error?.let { Text(it, color = web.danger) }
    }
    HorizontalDivider(color = web.line)
}

package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle

private enum class HookOperation { Register, Stop, Rotate }

@Composable
internal fun AdminWebhooks(state: AppState) {
    val hooks = rememberLoad { state.store.adminWebhooks() }
    var dialog by remember { mutableStateOf<HookOperation?>(null) }
    var selected by remember { mutableStateOf<AdminEndpoint?>(null) }
    var issued by remember { mutableStateOf<AdminIssued<AdminEndpoint>?>(null) }

    AdminPage("Webhook", action = {
        AdminButton("Webhook 등록", primary = true, icon = AppIcons.Add) { dialog = HookOperation.Register }
    }) {
        ContractNotes()
        AdminSection("엔드포인트") {
            AdminLoad(hooks) { list ->
                if (list.isEmpty()) AdminEmpty("등록한 webhook이 없습니다", "받을 주소를 등록하면 그때부터 생기는 이벤트를 보냅니다.")
                list.forEach { endpoint ->
                    key(endpoint.id) {
                        EndpointCard(state, endpoint) {
                            selected = endpoint
                            dialog = it
                        }
                    }
                }
            }
        }
    }
    dialog?.let { operation ->
        val close = { dialog = null; issued = null }
        val done: (AdminIssued<AdminEndpoint>?) -> Unit = {
            issued = it
            if (it == null) {
                state.message("Webhook을 중지했습니다")
                close()
            }
            hooks.reload()
        }
        val result = issued
        when {
            result != null -> AdminSecret(
                if (operation == HookOperation.Register) "Webhook 등록됨" else "서명 비밀 교체됨",
                result.secret, result.item.url, close = close,
            )
            operation == HookOperation.Register -> RegisterWebhook(state, close, done)
            else -> selected?.let { ConfirmWebhook(state, it, operation == HookOperation.Stop, close, done) }
        }
    }
}

@Composable
private fun ContractNotes() {
    val lineStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 15.sp, lineHeight = 24.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    AdminCard(gap = 6) {
        Box(Modifier.padding(bottom = 4.dp)) { AdminLabel("보내는 내용") }
        listOf(
            "문서 변경은 확정된 리비전마다, 댓글과 멘션은 실제로 생길 때마다 보냅니다. 등록한 뒤에 생긴 이벤트만 보냅니다.",
            "본문에는 ID, 리비전 번호, 행위자, 시각, 링크만 담고 제목·요약·댓글 내용은 담지 않습니다.",
            "Standard Webhooks 형식으로 webhook-id·webhook-timestamp·webhook-signature 헤더를 붙입니다. " +
                "같은 이벤트가 두 번 올 수 있으니 받는 쪽에서 webhook-id로 중복을 거르세요.",
            "2xx 응답만 성공입니다. 실패하면 5초, 30초, 2분, 10분, 1시간, 6시간, 24시간 뒤 다시 보내 모두 8번 시도합니다. " +
                "410 응답을 받으면 엔드포인트를 중지합니다.",
        ).forEach { line ->
            Row {
                Text("•", Modifier.padding(start = 4.dp).width(14.dp), style = lineStyle)
                Text(buildAnnotatedString {
                    append(line)
                    Regex("webhook-(id|timestamp|signature)").findAll(line).forEach {
                        addStyle(SpanStyle(fontFamily = FontFamily.Monospace), it.range.first, it.range.last + 1)
                    }
                }, style = lineStyle)
            }
        }
    }
    Spacer(Modifier.height(32.dp))
}

@Composable
private fun RegisterWebhook(state: AppState, close: () -> Unit, done: (AdminIssued<AdminEndpoint>) -> Unit) {
    val action = adminAction()
    var url by remember { mutableStateOf("") }
    var events by remember { mutableStateOf(adminEvents.keys.toSet()) }
    AdminDialog("Webhook 등록", close, "등록", action, submit = {
        action.run { done(state.store.registerAdminWebhook(url, events)) }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AdminField("받을 주소", url, hint = "예: http://192.168.0.20:8080/agent-docs", mono = true) { url = it }
            AdminHint("http·https 주소. 홈랩 안의 사설 주소도 됩니다.")
        }
        Column {
            AdminLabel("받을 이벤트")
            adminEvents.forEach { (event, label) ->
                AdminCheck(label, event in events, event) {
                    events = if (event in events) events - event else events + event
                }
            }
        }
    }
}

@Composable
private fun ConfirmWebhook(
    state: AppState,
    hook: AdminEndpoint,
    stop: Boolean,
    close: () -> Unit,
    done: (AdminIssued<AdminEndpoint>?) -> Unit,
) {
    val action = adminAction()
    AdminDialog(if (stop) "Webhook 중지" else "서명 비밀 교체", close, if (stop) "중지" else "교체",
        action, danger = stop, cancel = "닫기", submit = {
            action.run {
                if (stop) {
                    state.store.stopAdminWebhook(hook.id)
                    done(null)
                } else done(state.store.rotateAdminWebhook(hook.id))
            }
        }) {
        Text(hook.url, style = MonoStyle)
        Text(if (stop) "중지하면 더 보내지 않고 다시 켤 수 없습니다. 엔드포인트와 전달 기록은 남습니다. 다시 받으려면 새로 등록하세요."
            else "새 비밀로 바로 서명합니다. 받는 쪽 설정을 바꾸기 전까지 전달이 실패하고 일정에 따라 다시 보냅니다.")
    }
}

@Composable
private fun EndpointCard(state: AppState, endpoint: AdminEndpoint, select: (HookOperation) -> Unit) {
    var open by remember { mutableStateOf(false) }
    AdminCard(gap = 12) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(endpoint.url, Modifier.heightIn(min = 24.dp).wrapContentHeight(), style = MonoStyle,
                    fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 24.sp)
                AdminHint(endpoint.events.joinToString(" · ") { adminEvents[it] ?: it } +
                    " · ${adminDate(endpoint.createdAt)} 등록" +
                    endpoint.secretRotatedAt?.let { " · ${adminDate(it)} 비밀 교체" }.orEmpty())
                endpoint.stopReason?.let { reason ->
                    Text((if (reason == "owner") "소유자가 중지" else "수신처가 410 Gone으로 중지") +
                        endpoint.stoppedAt?.let { " · ${adminDate(it)}" }.orEmpty(),
                        Modifier.padding(top = 2.dp).background(LocalWebColors.current.wash, RoundedCornerShape(50))
                            .padding(horizontal = 8.dp).heightIn(min = 22.dp).wrapContentHeight(),
                        style = MaterialTheme.typography.labelSmall, color = LocalWebColors.current.muted)
                }
            }
            Row {
                AdminButton(if (open) "기록 닫기" else "전달 기록", small = true) { open = !open }
                AdminButton("비밀 교체", endpoint.active, small = true) { select(HookOperation.Rotate) }
                AdminButton("중지", endpoint.active, danger = true, small = true) { select(HookOperation.Stop) }
            }
        }
        if (open) Deliveries(state, endpoint)
    }
}

@Composable
private fun Deliveries(state: AppState, endpoint: AdminEndpoint) {
    val deliveries = rememberLoad(endpoint.active) { state.store.adminDeliveries(endpoint.id) }
    AdminLoad(deliveries) { list ->
        if (list.isEmpty()) AdminHint("아직 보낸 이벤트가 없습니다.")
        else {
            AdminTable(listOf("이벤트", "발생", "상태", "다음 시도", "webhook-id"),
                listOf(1f, 1f, 1.5f, 1f, 1.8f), list.size) { row, col ->
                val d = list[row]
                val colors = LocalStatusColors.current
                when (col) {
                    0 -> AdminCell((adminEvents[d.event] ?: d.event) + d.mentioned?.let { " @$it" }.orEmpty())
                    1 -> AdminCell(adminDate(d.occurredAt, true))
                    2 -> AdminCell(d.status(endpoint.active), when {
                        d.state == "failed" -> colors.danger
                        d.state == "succeeded" -> colors.ok
                        endpoint.active -> colors.warn
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    })
                    3 -> AdminCell(d.nextAttemptAt?.takeIf { endpoint.active }?.let { adminDate(it, true) } ?: "—")
                    4 -> Text(d.webhookId, style = MonoStyle)
                }
            }
            AdminButton("새로 고침", small = true, click = deliveries::reload)
        }
    }
}

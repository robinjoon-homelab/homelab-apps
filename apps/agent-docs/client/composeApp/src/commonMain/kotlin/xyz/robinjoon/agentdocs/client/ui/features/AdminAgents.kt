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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Instant

internal val scopeLabels = mapOf("read" to "읽기", "comment" to "댓글", "edit" to "편집")

internal val AdminConnection.kindLabel get() = if (kind == "script") "스크립트 토큰" else "에이전트(OAuth)"

@Composable
internal fun adminNow(): Instant {
    val now by produceState(Clock.System.now()) {
        while (true) {
            delay(1000)
            value = Clock.System.now()
        }
    }
    return now
}

@Composable
internal fun AdminAgents(state: AppState, notice: String?) {
    val connections = rememberLoad { state.store.adminConnections() }
    val spaces = rememberLoad { state.store.home() }
    val accounts = rememberLoad { state.store.adminAccounts() }
    AdminAgentContent(state, notice, connections, spaces, accounts)
}

@Composable
internal fun AdminAgentContent(
    state: AppState,
    notice: String?,
    connections: LoadHandle<List<AdminConnection>>,
    spaces: LoadHandle<List<ClientSpace>>,
    accounts: LoadHandle<List<AdminAccount>>,
) {
    var issuing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AdminAccount?>(null) }
    var revoking by remember { mutableStateOf<AdminConnection?>(null) }
    var paste by remember { mutableStateOf(false) }
    AdminPage("에이전트 연결", action = {
        AdminButton("스크립트 토큰 발급", primary = true, icon = AppIcons.Add) { issuing = true }
    }) {
        if (notice == "approved" || notice == "denied") {
            Text(if (notice == "approved") "에이전트 연결을 승인했습니다." else "에이전트 연결 요청을 거절했습니다.",
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp))
            Spacer(Modifier.height(16.dp))
        }
        SetupGuide(state) { paste = true }
        AdminSection("에이전트 계정") {
            AdminLoad(accounts) { list ->
                AdminLoad(spaces) { all ->
                    Column {
                        list.forEach { account ->
                            AdminCard(0) {
                                Row(Modifier.fillMaxWidth().padding(10.dp, 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        AdminCell(account.name, bold = true)
                                        GrantSummary(account, all)
                                        AdminHint(account.clients.joinToString())
                                    }
                                    AdminButton("계정 권한 변경", small = true) { editing = account }
                                }
                            }
                        }
                    }
                }
            }
        }
        AdminSection("연결") {
            AdminLoad(connections) { list ->
                if (list.isEmpty()) AdminEmpty("연결된 에이전트가 없습니다", "위 명령으로 MCP 서버를 추가하거나 스크립트 토큰을 발급하세요.")
                else ConnectionTable(list, accounts.value.orEmpty()) { revoking = it }
            }
        }
    }
    if (paste) PasteRequest(state) { paste = false }
    if (issuing || editing != null) {
        GrantDialog(state, editing, { issuing = false; editing = null }) {
            accounts.reload()
            connections.reload()
        }
    }
    revoking?.let { connection ->
        val action = adminAction()
        AdminDialog("연결 취소", { revoking = null }, "연결 취소", action, danger = true, cancel = "닫기", submit = {
            action.run {
                state.store.revokeAdminConnection(connection.id)
                revoking = null
                state.message("연결을 취소했습니다")
                connections.reload()
            }
        }) {
            Text("‘${connection.name}’의 이 연결만 취소합니다. 다른 세션과 계정 권한은 유지됩니다. 취소는 되돌릴 수 없습니다.")
            AdminHint(connection.id)
        }
    }
}

@Composable
private fun SetupGuide(state: AppState, paste: () -> Unit) {
    val endpoint = state.webUrl("/mcp") ?: return
    AdminCard(gap = 4) {
        AdminLabel("MCP 서버 추가")
        Column(Modifier.padding(start = 4.dp)) {
            Text("1. 쓰는 에이전트에 MCP 서버를 추가합니다.", Modifier.heightIn(min = 24.dp).wrapContentHeight(),
                fontSize = 15.sp, lineHeight = 24.sp)
            Spacer(Modifier.height(8.dp))
            CommandLine(state, "claude mcp add --scope user --transport http agent-docs $endpoint")
            Spacer(Modifier.height(6.dp))
            CommandLine(state, "codex mcp add agent-docs --url $endpoint")
            Spacer(Modifier.height(12.dp))
            Text(buildAnnotatedString {
                append("2. 로그인하면 브라우저에 ")
                withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append("연결 승인 화면") }
                append("이 열립니다. 같은 에이전트의 모든 세션이 계정 권한을 공유합니다.")
            }, Modifier.clickable(role = Role.Button, onClickLabel = "연결 승인 주소 열기", onClick = paste)
                .heightIn(min = 24.dp).wrapContentHeight(), fontSize = 15.sp, lineHeight = 24.sp)
            Spacer(Modifier.height(8.dp))
            CommandLine(state, "claude mcp login agent-docs")
            Spacer(Modifier.height(6.dp))
            CommandLine(state, "codex mcp login agent-docs")
            Spacer(Modifier.height(6.dp))
        }
    }
    Spacer(Modifier.height(32.dp))
}

@Composable
private fun CommandLine(state: AppState, command: String) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
        .padding(6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(command, Modifier.weight(1f).padding(start = 6.dp).horizontalScroll(rememberScrollState()), style = MonoStyle)
        AdminCopy(command, "복사", "명령을 복사했습니다", state::message)
    }
}

@Composable
private fun ConnectionTable(
    list: List<AdminConnection>,
    accounts: List<AdminAccount>,
    revoke: (AdminConnection) -> Unit,
) {
    val now = adminNow()
    AdminTable(listOf("이름 / 클라이언트", "종류", "계정", "생성", "마지막 사용", "만료", ""),
        listOf(207f, 84f, 345f, 72f, 84f, 77f, 105f), list.size) { row, col ->
        val item = list[row]
        val active = item.active(now)
        Column(Modifier.alpha(if (active || col == 6) 1f else .65f)) {
            when (col) {
                0 -> {
                    AdminCell(item.name.ifEmpty { "이름 없음" }, bold = true)
                    item.clientHost?.let { AdminHint(it) }
                }
                1 -> AdminCell(item.kindLabel)
                2 -> {
                    AdminCell(accountFor(accounts, item)?.name ?: "—")
                    AdminHint(item.id)
                }
                3 -> DateCell(adminDate(item.createdAt))
                4 -> DateCell(item.lastUsedAt?.let { relativeTime(it, now.toEpochMilliseconds()) } ?: "사용 안 함")
                5 -> Expiry(item, now)
                6 -> FlowRow {
                    AdminButton("연결 취소", item.revokedAt == null, danger = true, small = true) { revoke(item) }
                }
            }
        }
    }
}

@Composable
private fun DateCell(label: String) {
    BoxWithConstraints {
        val date = label.length == 10 && label[4] == '-' && label[7] == '-'
        AdminCell(if (date && maxWidth < 80.dp) label.take(5) + "\n" + label.drop(5) else label)
    }
}

@Composable
internal fun Expiry(item: AdminConnection, now: Instant, compact: Boolean = false) {
    val left = Instant.parse(item.expiresAt) - now
    val colors = LocalStatusColors.current
    when {
        item.revokedAt != null -> Tag("취소됨")
        !left.isPositive() -> Tag("만료됨", colors.dangerContainer, colors.danger)
        else -> {
            if (!compact) DateCell(adminDate(item.expiresAt))
            if (left.inWholeDays < 7) {
                val days = kotlin.math.ceil(left.inWholeMilliseconds / 86400000.0).toInt().coerceAtLeast(1)
                Tag(if (compact) "곧 만료" else "⚠ ${days}일 남음", colors.warnContainer, colors.warn)
            }
        }
    }
}

@Composable
private fun GrantDialog(state: AppState, existing: AdminAccount?, close: () -> Unit, reload: () -> Unit) {
    val spaces = rememberLoad { state.store.home() }
    val action = adminAction()
    var name by remember { mutableStateOf("") }
    var grant by remember { mutableStateOf(existing?.let { AdminGrant(it.spaces, state.owner && it.manageGlobalLibrary) } ?: AdminGrant()) }
    var issued by remember { mutableStateOf<AdminIssued<AdminConnection>?>(null) }
    issued?.let { result ->
        val item = result.item
        AdminSecret("스크립트 토큰 발급됨", result.secret,
            "‘${item.name}’ · ${adminDate(item.expiresAt)} 만료",
            token = true, close = close)
        return
    }
    AdminDialog(if (existing == null) "스크립트 토큰 발급" else "계정 권한 변경", close,
        if (existing == null) "발급" else "저장", action, canSubmit = spaces.value != null, submit = {
            action.run {
                if (existing == null) issued = state.store.issueAdminToken(name, grant)
                else {
                    state.store.updateAdminAccount(existing.id, grant)
                    close()
                    state.message("계정 권한을 바꿨습니다")
                }
                reload()
            }
        }) {
        if (existing == null) {
            AdminField("이름", name, hint = "예: CI 문서 동기화") { name = it }
            Text("스크립트마다 별도 에이전트 계정을 만듭니다.")
        } else AdminHint("‘${existing.name}’ 계정의 모든 세션에 다음 요청부터 적용됩니다.")
        AdminLoad(spaces) { all -> GrantFields(all, grant, state.owner) { grant = it } }
        if (existing == null) AdminField("만료 (일)", grant.days, Modifier.width(140.dp)) { grant = grant.copy(days = it) }
    }
}

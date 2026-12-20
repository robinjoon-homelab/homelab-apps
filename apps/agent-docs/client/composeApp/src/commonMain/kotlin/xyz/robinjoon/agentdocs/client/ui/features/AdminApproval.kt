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
import androidx.compose.ui.platform.LocalUriHandler
import kotlin.time.Instant

internal fun adminRequestId(origin: String, address: String): String? {
    val prefix = origin.trimEnd('/') + "/oauth/authorize?request="
    return address.trim().takeIf { it.startsWith(prefix) }?.removePrefix(prefix)
        ?.takeIf { it.matches(Regex("[a-fA-F0-9]{8}-(?:[a-fA-F0-9]{4}-){3}[a-fA-F0-9]{12}")) }
}

@Composable
internal fun PasteRequest(state: AppState, close: () -> Unit) {
    var address by remember { mutableStateOf("") }
    val action = adminAction()
    AdminDialog("에이전트 연결 요청", close, "열기", action, submit = {
        val id = adminRequestId(state.server.orEmpty(), address)
        if (id == null) action.error = "현재 서버의 연결 승인 주소를 확인하세요."
        else {
            close()
            state.navigate(Route.Feature("authorize", id = id))
        }
    }) {
        AdminField("연결 승인 주소", address) { address = it }
        AdminHint("직접 시작한 로그인에서 열린 ${state.server}/oauth/authorize?request=… 주소를 붙여넣으세요.")
    }
}

internal fun grantOptions(owner: Boolean, permission: String): Map<String, String> =
    mapOf("" to "허용 안 함") + scopeLabels.filterKeys {
        owner || permission == "edit" || it == "read" || (permission == "comment" && it == "comment")
    }

@Composable
internal fun GrantFields(
    spaces: List<ClientSpace>,
    grant: AdminGrant,
    owner: Boolean,
    change: (AdminGrant) -> Unit,
) {
    val visible = spaces.filter { !it.archived || it.id in grant.spaces }
    Column(Modifier.fillMaxWidth()) {
        Text("에이전트 계정 권한", style = MaterialTheme.typography.titleSmall)
        if (visible.isEmpty()) AdminHint("허용할 스페이스가 없습니다.")
        visible.forEach { space ->
            key(space.id) {
                Row(Modifier.fillMaxWidth().padding(10.dp, 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${space.name} /${space.slug}", Modifier.weight(1f), fontSize = 15.sp)
                    val options = grantOptions(owner, space.permission)
                    AdminSelect("${space.name} 권한", options, grant.spaces[space.id].orEmpty(), Modifier.width(118.dp)) { scope ->
                        val next = if (scope.isEmpty()) grant.spaces - space.id else grant.spaces + (space.id to scope)
                        change(grant.copy(spaces = next))
                    }
                }
                HorizontalDivider(color = LocalWebColors.current.line)
            }
        }
    }
    if (owner) GlobalGrant(grant, change)
}

@Composable
internal fun GrantSummary(account: AdminAccount, spaces: List<ClientSpace>) {
    val names = remember(spaces) { spaces.associate { it.id to it.name } }
    val details = account.spaces.entries.joinToString { (id, scope) ->
        "${names[id] ?: "삭제되었거나 볼 수 없는 스페이스"} · ${scopeLabels[scope]}"
    }.ifEmpty { "허용한 스페이스 없음" }
    Text(details + if (account.manageGlobalLibrary) " · 전역 라이브러리 관리" else "",
        style = MaterialTheme.typography.bodySmall)
}

internal fun AdminRequest.knownAccount(accounts: List<AdminAccount>) =
    accounts.firstOrNull { client.id in it.clients }

internal val AdminRequest.dynamicRegistration get() = client.kind == "registered" && client.id.startsWith("adc_")

internal fun AdminRequest.accountChoices(accounts: List<AdminAccount>): List<AdminAccount> =
    if (!dynamicRegistration || knownAccount(accounts) != null) emptyList()
    else accounts.filter { account -> account.clients.isNotEmpty() && account.clients.none { it.startsWith("script:") } }

internal fun AdminGrant.forApproval(account: AdminAccount?) =
    if (account == null) this else AdminGrant(days = days, accountId = account.id)

@Composable
private fun GlobalGrant(grant: AdminGrant, change: (AdminGrant) -> Unit) {
    Column {
        AdminCheck("전역 라이브러리 관리", grant.global) { change(grant.copy(global = !grant.global)) }
        AdminHint("모든 스페이스에서 쓰는 템플릿·라이프사이클 원본을 만들고 수정할 수 있습니다. 문서 접근 범위는 그대로입니다.")
    }
}

@Composable
internal fun AdminApproval(state: AppState, id: String) {
    val action = adminAction()
    ApprovalFrame(state, action) {
        if (id.isBlank()) {
            Unavailable("주소에 연결 요청이 없습니다.")
            return@ApprovalFrame
        }
        val request = rememberLoad(id) { state.store.adminRequest(id) }
        val failure = (request.state as? Load.Failed)?.error?.message.orEmpty()
        if ("찾을 수 없" in failure || "접근 권한" in failure) {
            Unavailable("연결 요청을 찾을 수 없거나 이미 만료되었습니다.")
        } else AdminLoad(request) { data ->
            val spaces = rememberLoad { state.store.home() }
            val accounts = rememberLoad { state.store.adminAccounts() }
            AdminLoad(spaces) { all ->
                AdminLoad(accounts) { available ->
                    if (!action.busy && Instant.parse(data.expiresAt) <= adminNow()) Unavailable("연결 요청이 만료되었습니다.")
                    else ApprovalForm(state, data, all, available, action)
                }
            }
        }
    }
}

@Composable
internal fun ApprovalFrame(state: AppState, action: AdminAction, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.TopCenter) {
        val compact = maxWidth <= 480.dp
        Column(Modifier.widthIn(max = 552.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = maxHeight * .1f, bottom = 48.dp)) {
            AdminCard(if (compact) 16 else 28, 14) {
                Column(Modifier.padding(vertical = if (compact) 4.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
            }
            Spacer(Modifier.height(12.dp))
            AdminButton("뒤로", enabled = !action.busy, small = true, icon = AppIcons.Back) {
                if (state.canGoBack) state.back() else state.replace(Route.Feature("agents"))
            }
        }
    }
}

@Composable
private fun Unavailable(message: String) {
    Text("연결 요청을 처리할 수 없습니다", fontWeight = FontWeight.Bold, fontSize = 20.sp)
    Text(message)
    AdminHint("에이전트에서 로그인 명령을 다시 실행하면 새 요청이 열립니다.")
}

@Composable
internal fun ApprovalForm(state: AppState, request: AdminRequest, spaces: List<ClientSpace>,
    accounts: List<AdminAccount>, action: AdminAction) {
    val handler = LocalUriHandler.current
    var grant by remember(request.id) { mutableStateOf(AdminGrant()) }
    var selected by remember(request.id) { mutableStateOf("") }
    val known = request.knownAccount(accounts)
    val choices = request.accountChoices(accounts)
    val account = known ?: choices.firstOrNull { it.id == selected }
    fun finish(approved: Boolean) {
        action.run {
            val target = state.store.decideAdminRequest(request, if (approved) grant.forApproval(account) else null)
            val opened = runCatching { handler.openUri(target) }.isSuccess
            state.replace(Route.Feature("agents", id = if (approved) "approved" else "denied"))
            if (!opened) state.message("클라이언트로 돌아가지 못했습니다. 에이전트에서 다시 로그인하세요.")
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AdminLabel("에이전트 연결 요청")
        Text(request.label, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
        Text("${request.client.name.ifEmpty { request.label }}이(가) Agent Docs 문서에 접근하려고 합니다.")
        if (request.client.host == null) {
            AdminHint("호스트로 확인할 수 없는 직접 등록 클라이언트입니다. 클라이언트 ID: ${request.client.id}")
        } else AdminHint("클라이언트 ID · ${request.client.id}")
    }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
        .padding(14.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Fact("클라이언트", if (request.client.kind == "metadata_document") "클라이언트 메타데이터 문서로 확인한 클라이언트" else "등록된 클라이언트")
        Fact("승인 후 돌아갈 곳", request.redirectHost)
        Fact("요청한 권한", scopeLabels[request.requestedScope] ?: "지정 안 함")
    }
    if (request.warn) AdminWarning("돌아갈 주소(${request.redirectHost})가 클라이언트 호스트(${request.client.host})와 다릅니다. 직접 시작한 요청인지 확인하세요.")
    AdminHint("직접 시작한 요청인지 확인하세요. 문서 내용이 모델 제공자에게 전달될 수 있습니다.")
    if (known == null && request.dynamicRegistration) {
        val labels = choices.associate { it.id to "${it.name} · ${it.clients.joinToString()}" }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AdminFieldLabel("에이전트 계정")
            AdminSelect("에이전트 계정", mapOf("" to "새 계정 만들기") + labels, selected) { selected = it }
            AdminHint("이름만으로 신원을 확인할 수 없습니다. 같은 에이전트일 때만 기존 계정을 선택하세요.")
        }
    }
    if (account == null) GrantFields(spaces, grant, state.owner) { grant = it }
    else {
        AdminCell("${account.name} · 모든 세션이 아래 권한을 공유합니다.", bold = true)
        GrantSummary(account, spaces)
    }
    AdminField("만료 (일)", grant.days, Modifier.width(140.dp)) { grant = grant.copy(days = it) }
    AdminError(action)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth <= 414.dp
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            val size = if (compact) Modifier.weight(1f) else Modifier
            AdminButton("거절", !action.busy, modifier = size) { finish(false) }
            AdminButton("승인", !action.busy, primary = true, modifier = size) { finish(true) }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 390.dp) Column {
            AdminHint(label)
            AdminCell(value)
        } else Row {
            AdminHint(label, Modifier.width(120.dp))
            AdminCell(value)
        }
    }
}

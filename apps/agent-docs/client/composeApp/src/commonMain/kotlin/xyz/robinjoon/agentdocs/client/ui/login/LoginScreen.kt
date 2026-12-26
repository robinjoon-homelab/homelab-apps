package xyz.robinjoon.agentdocs.client.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import xyz.robinjoon.agentdocs.client.ui.AppState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import xyz.robinjoon.agentdocs.client.ui.LocalShell

const val DEFAULT_SERVER = "https://agent-docs.homelab.robinjoon.xyz"

/**
 * Problem with a typed server address, or null. Plain http is only for a server on this machine, as the store
 * allows; the store checks the address again before any request.
 */
fun serverProblem(address: String): String? = when {
    address.isBlank() -> "서버 주소를 입력하세요."
    address.startsWith("https://") -> null
    Regex("http://(localhost|127[.]0[.]0[.]1)(:[0-9]{1,5})?").matches(address) -> null
    else -> "서버 주소는 https://로 시작해야 합니다."
}

/**
 * S-01 login: one button opens GitHub in the system browser, and the app comes back on its own once GitHub
 * and the server have checked the account. The app never sees the GitHub password or token. The login is kept
 * on the device, so the app opens on the same account next time until it runs out or the user logs out.
 *
 * Why the user is here (a login that ran out) and why the last attempt failed sit between the text and the
 * button, as S-01 places them. A saved login that is still unchecked and a logout that did not finish can be
 * tried again below it.
 */
@Composable
fun LoginScreen(state: AppState) {
    var server by remember { mutableStateOf(DEFAULT_SERVER) }
    var inputError by remember { mutableStateOf<String?>(null) }
    var loggingOut by remember { mutableStateOf(false) }
    val flow = remember {
        LoginFlow.forStore(state.store, state.loginBrowser, state.scope) {
            state.onSessionChanged()
            state.message("@${state.login.orEmpty()} 계정으로 로그인했습니다.")
        }
    }
    // Leaving the screen releases a login still waiting for the browser; a callback already in hand finishes.
    DisposableEffect(flow) { onDispose { flow.cancel() } }
    val status = flow.status

    fun login() {
        val address = server.trim().trimEnd('/')
        inputError = serverProblem(address)
        if (inputError == null && !loggingOut && !flow.busy) flow.start(address)
    }

    var showAddress by remember { mutableStateOf(false) }
    val web = LocalWebColors.current
    val inset = (LocalShell.current.maxWidth * 0.06f).coerceIn(16.dp, 32.dp)
    Box(Modifier.fillMaxSize().background(web.surface)) {
        Box(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 64.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 416.dp).fillMaxWidth().background(web.paper, GroupShape)
                    .border(1.dp, web.line, GroupShape).padding(horizontal = inset, vertical = 40.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(44.dp).background(web.wash, GroupShape), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.Document, null, Modifier.size(28.dp), tint = web.action)
                }
                Text("Agent Docs", color = web.ink, fontSize = 30.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold)
                Text("사람과 에이전트가 같은 문서를 읽고 씁니다.", color = web.muted, textAlign = TextAlign.Center,
                    fontSize = 15.sp, lineHeight = 24.sp)
                state.loginNotice?.let { LoginReason(it) }
                (status as? LoginStatus.Failed)?.let { LoginReason(it.message) }
                if (showAddress) OutlinedTextField(
                    value = server,
                    onValueChange = {
                        server = it
                        inputError = null
                    },
                    label = { Text("서버 주소") },
                    singleLine = true,
                    enabled = !flow.busy,
                    isError = inputError != null,
                    supportingText = inputError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { login() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                val enabled = !flow.busy && !loggingOut && server.isNotBlank()
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 44.dp)
                        .background(if (enabled) web.action else web.wash, ControlShape)
                        .clickable(enabled = enabled, role = Role.Button, onClick = ::login),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AppIcons.GitHub, contentDescription = null, modifier = Modifier.size(18.dp), tint = if (enabled) web.onAction else web.muted)
                    Text("GitHub로 로그인", Modifier.padding(start = 6.dp), color = if (enabled) web.onAction else web.muted,
                        fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
                LoginProgress(status, onCancel = flow::cancel)
                if (state.sessionCheck.skipped) {
                    MutedSmall("저장된 로그인을 아직 확인하지 못했습니다. 로그인 정보는 이 기기에 그대로 있습니다.")
                    OutlinedButton(enabled = !flow.busy, onClick = state.sessionCheck::start) { Text("저장된 로그인 다시 확인") }
                }
                state.logoutProblem?.let { problem ->
                    LoginReason(problem)
                    OutlinedButton(
                        enabled = !flow.busy && !loggingOut,
                        onClick = {
                            loggingOut = true
                            state.launch {
                                try {
                                    state.logout()
                                } finally {
                                    loggingOut = false
                                }
                            }
                        },
                    ) { Text(if (loggingOut) "로그아웃하는 중…" else "다시 로그아웃") }
                }
            }
        }
        LoginHeader(state, editable = !flow.busy && !loggingOut) { showAddress = !showAddress }
    }
}

@Composable
private fun LoginHeader(state: AppState, editable: Boolean, address: () -> Unit) {
    val dark = when (state.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Box(Modifier.weight(1f))
        WebIconButton(AppIcons.Settings, "서버 주소 설정", address, enabled = editable)
        WebIconButton(
            if (dark) AppIcons.Sun else AppIcons.Moon,
            if (dark) "라이트 모드로 전환" else "다크 모드로 전환",
            { state.themeMode = if (dark) ThemeMode.LIGHT else ThemeMode.DARK },
            pressed = dark,
        )
    }
}

@Composable
private fun LoginProgress(status: LoginStatus, onCancel: () -> Unit) {
    val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when (status) {
        LoginStatus.Idle -> Unit
        LoginStatus.Preparing, LoginStatus.InBrowser, LoginStatus.Completing -> {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = live) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            when (status) {
                                LoginStatus.Preparing -> "GitHub 로그인을 준비하는 중…"
                                LoginStatus.InBrowser -> "브라우저에서 GitHub 로그인을 마치면 앱으로 자동으로 돌아옵니다."
                                else -> "로그인을 확인하는 중…"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (status == LoginStatus.InBrowser) {
                        Text(
                            "${LOGIN_TIMEOUT_MILLIS / 60_000}분 안에 끝내지 않으면 취소됩니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (status != LoginStatus.Completing) {
                        TextButton(onClick = onCancel) { Text("취소") }
                    }
                }
            }
        }
        // Shown above the button by LoginReason.
        is LoginStatus.Failed -> Unit
        LoginStatus.Cancelled -> Text(
            "로그인을 취소했습니다.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = live,
        )
    }
}

/** A reason in the danger box: the login ran out, or the last attempt failed. */
@Composable
private fun LoginReason(text: String) {
    val web = LocalWebColors.current
    Text(
        text,
        color = web.danger,
        fontSize = 14.sp,
        lineHeight = 22.4.sp,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.fillMaxWidth()
            .background(web.dangerBg, ControlShape).border(1.dp, web.danger, ControlShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

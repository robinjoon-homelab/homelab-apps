package xyz.robinjoon.agentdocs.client.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.MeasureDocument
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.ActorChip
import xyz.robinjoon.agentdocs.client.ui.common.BadgeTone
import xyz.robinjoon.agentdocs.client.ui.common.ButtonKind
import xyz.robinjoon.agentdocs.client.ui.common.ConfirmDialog
import xyz.robinjoon.agentdocs.client.ui.common.WebBadge
import xyz.robinjoon.agentdocs.client.ui.common.WebButton
import xyz.robinjoon.agentdocs.client.ui.common.WebCard
import xyz.robinjoon.agentdocs.client.ui.common.WebPage
import xyz.robinjoon.agentdocs.client.ui.common.WebSectionTitle
import xyz.robinjoon.agentdocs.client.ui.common.WebSegmented
import xyz.robinjoon.agentdocs.client.ui.common.userMessage
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/**
 * App settings, which the web has no page for: the connection and the theme. Space settings, agent connections,
 * data and webhooks have their own screens in the sidebar, like the web's settings section.
 */
@Composable
fun SettingsScreen(state: AppState) {
    var confirmLogout by remember { mutableStateOf(false) }
    val web = LocalWebColors.current
    val body = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp)
    WebPage(title = "앱 설정", maxWidth = MeasureDocument) {
        WebSectionTitle("연결")
        WebCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.isLocal) {
                    Text("로컬 샘플", color = web.ink, style = body.copy(fontWeight = FontWeight.W700))
                    Text("이 기기에만 저장되는 샘플 공간입니다. 서버에 로그인하면 웹과 같은 문서를 편집합니다.", color = web.muted, style = body)
                    if (state.sessionCheck.localFallback) {
                        Text("저장된 로그인을 아직 확인하지 못했습니다. 로그인 정보는 이 기기에 그대로 있습니다.", color = web.danger, style = body)
                        WebButton("저장된 로그인 다시 확인", state::recheckSession)
                    }
                    state.logoutProblem?.let { problem ->
                        Text(problem, color = web.danger, style = body)
                        WebButton("다시 로그아웃", { logout(state) })
                    }
                    WebButton("서버에 로그인", { state.navigate(Route.Login) }, kind = ButtonKind.PRIMARY)
                } else {
                    ActorChip(state.login.orEmpty())
                    Text(state.server.orEmpty(), color = web.muted, style = body)
                    if (state.owner) WebBadge("계정 소유자", BadgeTone.NEUTRAL)
                    WebButton("로그아웃", { confirmLogout = true }, icon = AppIcons.Logout)
                }
            }
        }
        WebSectionTitle("화면 테마", Modifier.padding(top = 32.dp))
        WebSegmented(
            options = listOf(ThemeMode.SYSTEM to "시스템", ThemeMode.LIGHT to "밝게", ThemeMode.DARK to "어둡게"),
            selected = state.themeMode,
            onSelect = { state.themeMode = it },
        )
    }
    if (confirmLogout) {
        ConfirmDialog(
            title = "로그아웃할까요?",
            body = "서버 세션을 끝내고 이 기기에 보관한 로그인도 지운 뒤 로컬 샘플로 돌아갑니다. 서버의 문서는 그대로 남습니다.",
            confirm = "로그아웃",
            onConfirm = {
                confirmLogout = false
                logout(state)
            },
            onDismiss = { confirmLogout = false },
        )
    }
}

/** Logs out in the app's scope, so leaving the screen does not stop it half way. */
private fun logout(state: AppState) {
    state.launch { state.logout() }
}

private val SLUG = Regex("[a-z0-9]+(-[a-z0-9]+)*")

/** S-02 new space: name, URL slug and optional description; only the owner sees it. */
@Composable
fun NewSpaceDialog(state: AppState, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var slug by remember { mutableStateOf("") }
    var slugEdited by remember { mutableStateOf(false) }
    var description by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val slugValue = if (slugEdited) slug else name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
    val slugProblem = when {
        slugValue.isEmpty() -> "영문 소문자·숫자·-로 슬러그를 정하세요."
        !SLUG.matches(slugValue) -> "슬러그는 영문 소문자, 숫자와 -만 쓸 수 있습니다."
        else -> null
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("새 스페이스") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("이름") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = slugValue,
                    onValueChange = {
                        slugEdited = true
                        slug = it
                    },
                    label = { Text("URL 슬러그") },
                    singleLine = true,
                    isError = name.isNotBlank() && slugProblem != null,
                    supportingText = { Text(slugProblem ?: "주소 /s/$slugValue 로 엽니다.") },
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("설명 (선택)") },
                    minLines = 2,
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && name.isNotBlank() && slugProblem == null,
                onClick = {
                    busy = true
                    error = null
                    state.launch {
                        try {
                            val space = state.store.createSpace(name.trim(), slugValue, description.trim())
                            state.refreshSpaces()
                            onDismiss()
                            state.navigate(Route.Space(space.slug))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.userMessage()
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text(if (busy) "만드는 중…" else "만들기") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("취소") } },
    )
}

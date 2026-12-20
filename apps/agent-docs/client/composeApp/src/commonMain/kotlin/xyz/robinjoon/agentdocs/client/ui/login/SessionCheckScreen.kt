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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import xyz.robinjoon.agentdocs.client.ui.theme.LocalStatusColors

/**
 * First screen while the saved login is checked. A check that fails for now keeps the login on the device and
 * offers a retry, or the local sample in the meantime. When the keychain needs permission, only the unlock button
 * lets the system ask, and the password goes into the system's own window, never into this app.
 */
@Composable
fun SessionCheckScreen(check: SessionCheck) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 416.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Agent Docs", style = MaterialTheme.typography.headlineMedium)
                val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                when (val status = check.status) {
                    SessionCheckStatus.Checking -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = live,
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("저장된 로그인을 확인하는 중…", style = MaterialTheme.typography.bodyMedium)
                    }
                    SessionCheckStatus.Unlocking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = live,
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("macOS 창에서 키체인 접근에 답하세요…", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            "암호는 macOS가 띄운 창에만 입력하세요. 창이 보이지 않으면 다른 창 뒤에 있는지 확인하세요.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    is SessionCheckStatus.Locked -> {
                        val colors = LocalStatusColors.current
                        Surface(
                            color = if (status.declined) colors.dangerContainer else colors.warnContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (status.declined) {
                                    "키체인 접근이 허용되지 않아 저장된 로그인을 열지 못했습니다."
                                } else {
                                    "저장된 로그인을 열려면 macOS 키체인 접근을 허용해야 합니다."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = live.padding(12.dp),
                            )
                        }
                        Text(
                            "버튼을 누르면 macOS가 직접 암호를 묻습니다. 암호는 그 창에만 입력하세요. 허용하지 않아도 로그인 " +
                                "정보는 이 기기에 그대로 있고, 그동안 이 기기에만 저장되는 로컬 샘플을 열 수 있습니다.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(onClick = check::unlock, modifier = Modifier.fillMaxWidth()) { Text("키체인 접근 허용") }
                        OutlinedButton(onClick = check::useLocal, modifier = Modifier.fillMaxWidth()) { Text("로컬 샘플 열기") }
                    }
                    is SessionCheckStatus.Failed -> {
                        Surface(
                            color = LocalStatusColors.current.dangerContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(status.message, style = MaterialTheme.typography.bodyMedium, modifier = live.padding(12.dp))
                        }
                        Text(
                            "로그인 정보는 이 기기에 그대로 있습니다. 연결을 확인하고 다시 시도하거나, 그동안 이 기기에만 " +
                                "저장되는 로컬 샘플을 열 수 있습니다. 로컬 샘플에 쓴 내용은 서버로 올라가지 않습니다.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(onClick = check::start, modifier = Modifier.fillMaxWidth()) { Text("다시 시도") }
                        OutlinedButton(onClick = check::useLocal, modifier = Modifier.fillMaxWidth()) { Text("로컬 샘플 열기") }
                    }
                    is SessionCheckStatus.Ready -> Unit
                }
            }
        }
    }
}

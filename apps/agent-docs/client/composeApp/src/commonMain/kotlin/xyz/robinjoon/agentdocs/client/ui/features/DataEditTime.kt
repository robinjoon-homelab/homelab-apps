package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import xyz.robinjoon.agentdocs.client.DataMeasure
import xyz.robinjoon.agentdocs.client.DataStatistics
import xyz.robinjoon.agentdocs.client.editStatistics
import xyz.robinjoon.agentdocs.client.ui.AppState

@Composable
fun DataEditTime(state: AppState, documentId: String) {
    if (state.isLocal) return
    key(documentId, state.session) {
        var open by remember { mutableStateOf(false) }
        var value by remember { mutableStateOf<DataStatistics?>(null) }
        var failed by remember { mutableStateOf(false) }
        Column {
            Text(if (open) "▼ 편집 시간" else "▶ 편집 시간", Modifier.clickable(role = Role.Button) { open = !open })
            if (open) {
                LaunchedEffect(Unit) {
                    failed = false
                    try {
                        value = state.store.editStatistics(documentId)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        failed = true
                    }
                }
                if (failed) Text("편집 시간을 불러오지 못했습니다. 문서 편집은 계속할 수 있습니다.")
                if (value == null && !failed) Text("불러오는 중…")
                value?.let {
                    Text("사람")
                    Text(it.human.elapsed(), Modifier.padding(start = 40.dp))
                    Text("에이전트 명시 종료")
                    Text(it.explicit.elapsed(), Modifier.padding(start = 40.dp))
                    Text("에이전트 추정 종료")
                    Text(it.estimated.elapsed(), Modifier.padding(start = 40.dp))
                    Text("아직 열린 구간")
                    Text("${it.openCount}건, 합계에서 제외", Modifier.padding(start = 40.dp))
                }
                Text("사람 시간은 첫 입력부터 마지막 저장된 입력까지입니다. 추정 종료는 명시 종료와 따로 계산합니다.")
            }
        }
    }
}

private fun DataMeasure.elapsed() = "${milliseconds / 60000}분 ${milliseconds / 1000 % 60}초 · ${count}건"

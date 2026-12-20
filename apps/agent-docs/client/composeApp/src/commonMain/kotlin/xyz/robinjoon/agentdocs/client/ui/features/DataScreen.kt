package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.Route

@Composable
fun DataScreen(state: AppState, route: Route.Feature) {
    if (!state.owner || state.isLocal) {
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            DataHeading("찾을 수 없습니다", true)
            Text("주소가 잘못되었거나 접근할 수 없는 페이지입니다.")
            DataButton("홈으로") { state.navigateTop(Route.Home) }
        }
        return
    }
    key(state.session, route) {
        var loading by remember { mutableStateOf(true) }
        LaunchedEffect(loading) {
            if (loading) {
                state.refreshSpaces()
                loading = false
            }
        }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 832.dp).fillMaxWidth().padding(24.dp)) {
                when {
                    loading -> Text("불러오는 중…")
                    state.spacesError != null -> {
                        Text(state.spacesError.orEmpty())
                        DataButton("다시 시도") { loading = true }
                    }
                    else -> DataForm(state, rememberNativeFiles())
                }
            }
        }
    }
}

@Composable
internal fun DataForm(state: AppState, native: NativeFiles) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(state.spaces.firstOrNull()?.slug.orEmpty()) }
    val tool = rememberTextFieldState("Markdown")
    var files by remember { mutableStateOf<List<DataFile>>(emptyList()) }
    var result by remember { mutableStateOf<List<DataResult>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun runAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "작업에 실패했습니다."
            } finally {
                busy = false
            }
        }
    }

    fun export(space: String?) = runAction {
        native.save(NativeFile("agent-docs.zip", "application/zip", state.store.exportData(space)))
    }

    val field = Modifier.fillMaxWidth().background(if (darkData()) Color(0xff3b3b3b) else Color.White)
        .border(1.dp, Color(0xff818181), RoundedCornerShape(2.dp)).padding(horizontal = 4.dp)
    Spacer(Modifier.height(19.dp))
    DataHeading("데이터 가져오기·내보내기", true)
    Spacer(Modifier.height(20.dp))
    DataText("스페이스")
    Spacer(Modifier.height(8.dp))
    var open by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        Row(field.heightIn(min = 19.dp).clickable(enabled = !busy && state.spaces.isNotEmpty()) { open = true }
            .semantics { contentDescription = "스페이스" }, verticalAlignment = Alignment.CenterVertically) {
            Text(state.space(selected)?.name.orEmpty(), Modifier.weight(1f), fontSize = 13.sp, lineHeight = 17.sp)
            val ink = LocalContentColor.current
            Canvas(Modifier.size(8.dp)) {
                val middle = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * .75f)
                drawLine(ink, androidx.compose.ui.geometry.Offset(0f, size.height * .25f), middle, 1.dp.toPx())
                drawLine(ink, middle, androidx.compose.ui.geometry.Offset(size.width, size.height * .25f), 1.dp.toPx())
            }
        }
        DropdownMenu(open, { open = false }, Modifier.width(width)) {
            state.spaces.forEach { space ->
                DropdownMenuItem(text = { Text(space.name) }, onClick = { selected = space.slug; open = false })
            }
        }
    }
    Spacer(Modifier.height(32.dp))
    DataHeading("마크다운 폴더 가져오기")
    Spacer(Modifier.height(18.dp))
    DataText("폴더 안의 마크다운과 이미지를 가져옵니다. 같은 경로의 문서는 덮어쓰지 않습니다. 실패한 파일이 있어도 성공한 문서와 업로드된 이미지는 유지됩니다.")
    Spacer(Modifier.height(16.dp))
    DataText("원본 도구")
    Spacer(Modifier.height(8.dp))
    BasicTextField(tool, field.padding(vertical = 3.dp).semantics { contentDescription = "원본 도구" },
        enabled = !busy, lineLimits = TextFieldLineLimits.SingleLine, inputTransformation = InputTransformation.maxLengthTrim(100),
        cursorBrush = SolidColor(LocalContentColor.current),
        textStyle = MaterialTheme.typography.bodySmall.copy(color = LocalContentColor.current, fontSize = 13.sp, lineHeight = 17.sp))
    Spacer(Modifier.height(19.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DataButton("파일 선택", !busy, "가져올 폴더") {
            runAction {
                val folder = native.pickFolder() ?: return@runAction
                files = folder.map { DataFile(it.name, it.mediaType, it.bytes) }
                result = emptyList()
            }
        }
        Text(when (files.size) {
            0 -> "선택된 파일 없음"
            1 -> files.single().path.substringAfterLast('/')
            else -> "파일 ${files.size}개"
        }, fontSize = 12.sp, lineHeight = 16.sp)
    }
    Spacer(Modifier.height(15.dp))
    DataText("${files.size}개 파일 선택. 로컬 절대 경로는 전송하지 않습니다.")
    Spacer(Modifier.height(23.dp))
    DataButton("가져오기", !busy && selected.isNotEmpty() && tool.text.isNotBlank() && files.isNotEmpty()) {
        runAction {
            result = state.store.importData(selected, tool.text.toString(), files)
            if (result.any { it.status == "created" }) state.refreshDocuments(selected)
        }
    }
    SelectionContainer {
        Column(Modifier.padding(start = 24.dp)) {
            result.forEach { row ->
                DataText(buildString {
                    append("• ${row.path}: ${row.status}")
                    row.code?.let { append(" ($it)") }
                    row.relatedPath?.let { append(": $it") }
                })
            }
        }
    }
    Spacer(Modifier.height(40.dp))
    DataHeading("ZIP 내보내기")
    Spacer(Modifier.height(18.dp))
    DataText("휴지통과 보관 공간, 문서 이력과 첨부 원본을 포함합니다.")
    Spacer(Modifier.height(23.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DataButton("전체 내보내기", !busy) { export(null) }
        DataButton("선택한 스페이스 내보내기", !busy && selected.isNotEmpty()) { export(selected) }
    }
    Spacer(Modifier.height(16.dp))
    if (busy) DataText("처리 중입니다.")
    error?.let { SelectionContainer { DataText(it) } }
}

@Composable
private fun darkData() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@Composable
private fun dataStyle() = MaterialTheme.typography.bodyMedium.copy(
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

@Composable
private fun DataText(label: String) {
    Text(label, style = dataStyle(), fontSize = 15.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal)
}

@Composable
private fun DataHeading(label: String, main: Boolean = false) {
    Text(label, style = dataStyle(), fontSize = if (main) 30.sp else 22.5.sp,
        lineHeight = if (main) 39.sp else 29.25.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun DataButton(label: String, enabled: Boolean = true, description: String = label, onClick: () -> Unit) {
    val dark = darkData()
    val background = if (dark) Color(0xff6b6b6b) else Color(0xffefefef)
    Text(label, Modifier.background(background.copy(alpha = if (enabled) 1f else .35f), RoundedCornerShape(3.dp))
        .border(1.dp, if (dark) Color.Transparent else Color(0xff888888), RoundedCornerShape(3.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description }.padding(horizontal = 8.dp, vertical = 2.dp),
        color = (if (dark) Color.White else Color.Black).copy(alpha = if (enabled) 1f else .38f),
        style = dataStyle(), fontSize = 13.33.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal)
}

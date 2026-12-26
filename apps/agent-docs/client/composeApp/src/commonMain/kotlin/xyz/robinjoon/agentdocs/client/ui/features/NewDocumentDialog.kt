package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.createFlow
import xyz.robinjoon.agentdocs.client.editor.flow.flowFrames
import xyz.robinjoon.agentdocs.client.editor.flow.flowThemes
import xyz.robinjoon.agentdocs.client.editor.flow.newFlow
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.common.userMessage
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons

/** S-03 new document: a flow document with one empty screen, opened for editing once it is made. */
@Composable
fun NewDocumentDialog(state: AppState, request: NewDocumentRequest, close: () -> Unit) {
    val space = request.space
    var title by remember { mutableStateOf("") }
    var path by remember { mutableStateOf(request.parent.orEmpty()) }
    var frame by remember { mutableStateOf("phone") }
    var prefix by remember { mutableStateOf("M") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val blocks = remember(frame, prefix) { newFlow(frame, prefix) }
    // 같은 입력을 다시 보낼 때만 같은 작업 ID를 쓴다. 응답을 놓친 재시도가 문서를 두 번 만들지 않는다.
    val operation = remember(title, path, blocks) { Uuid.random().toString() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(operation) { error = null }

    fun create() {
        busy = true
        error = null
        scope.launch {
            try {
                val document = state.store.createFlow(space, title, path, blocks, operation)
                state.refreshDocuments(space)
                close()
                state.navigate(Route.Feature(FeatureKeys.DESIGN, space, document.id))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.userMessage()
            } finally {
                busy = false
            }
        }
    }

    CreationFrame({ if (!busy) close() }, footer = {
        CreationButton("취소", enabled = !busy) { close() }
        CreationButton(if (busy) "만드는 중…" else "문서 만들기", primary = true, enabled = !busy, click = ::create)
    }) {
        val parent = request.parent?.trimEnd('/')?.let { " / $it" }.orEmpty()
        CreationHint("새 문서가 만들어질 스페이스 · " + (state.space(space)?.name ?: space) + parent)
        CreationInput("제목", title, !busy) { title = it }
        CreationInput("경로", path, !busy, "guides/setup") { path = it }
        CreationHint("슬래시 앞부분은 상위 경로입니다. 예: guides/setup은 guides 아래에 놓입니다.")
        Text("문서 기본 틀")
        FrameSelect(frame, !busy) { frame = it }
        CreationInput("화면 ID 접두어", prefix, !busy) { input ->
            prefix = input.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(4)
        }
        CreationHint("기본 테마 Homelab ${flowThemes["homelab"]}으로 편집을 시작합니다. 빈 화면 ${prefix.ifEmpty { "S" }}-01 하나가 들어 있습니다.", 15)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun CreationFrame(close: () -> Unit, footer: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(horizontal = 16.dp).widthIn(max = 520.dp).fillMaxWidth().fillMaxHeight(.9f).wrapContentHeight(),
            shape = RoundedCornerShape(12.dp)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(20.dp, 16.dp, 20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("새 문서", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    IconButton(close, Modifier.size(32.dp)) { Icon(AppIcons.Close, "닫기", Modifier.size(16.dp)) }
                }
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(20.dp, 8.dp, 20.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(20.dp, 12.dp, 20.dp, 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), content = footer)
            }
        }
    }
}

@Composable
private fun CreationHint(text: String, size: Int = 13) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = size.sp, lineHeight = (size * 1.6f).sp)
}

@Composable
private fun CreationInput(label: String, value: String, enabled: Boolean, hint: String = "", change: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        BasicTextField(value, change,
            modifier = Modifier.fillMaxWidth().heightIn(min = 34.dp).semantics { contentDescription = label }
                .border(1.dp, colors.outline, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            enabled = enabled, singleLine = true, cursorBrush = SolidColor(colors.primary),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
            decorationBox = { inner ->
                Box {
                    if (hint.isNotEmpty() && value.isEmpty()) CreationHint(hint)
                    inner()
                }
            })
    }
}

@Composable
private fun FrameSelect(selected: String, enabled: Boolean, change: (String) -> Unit) {
    val options = flowFrames.mapValues { (_, frame) -> "${frame.label} ${frame.width}×${frame.height}" }
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.semantics { contentDescription = "문서 기본 틀" }) {
        CreationButton(options.getValue(selected) + "  ▾", small = true, enabled = enabled) { expanded = true }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { expanded = false; change(id) })
            }
        }
    }
}

@Composable
private fun CreationButton(
    text: String,
    primary: Boolean = false,
    small: Boolean = false,
    enabled: Boolean = true,
    click: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(6.dp)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val base = Modifier.alpha(if (enabled) 1f else .5f).clip(shape).hoverable(interaction, enabled)
    val style = if (primary) base.background(colors.primary) else base.border(1.dp, colors.outline, shape)
    Box(
        style.background(colors.onSurface.copy(alpha = if (hovered) .08f else 0f))
            .clickable(enabled, role = Role.Button, onClick = click)
            .heightIn(min = if (small) 32.dp else 36.dp)
            .padding(horizontal = if (small) 9.dp else 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (primary) colors.onPrimary else colors.onSurface,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = if (small) 13.sp else 14.sp, lineHeight = 20.sp)
    }
}

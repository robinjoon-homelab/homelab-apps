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
import xyz.robinjoon.agentdocs.client.ui.featureAllowed
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun AdminScreen(state: AppState, route: Route.Feature) {
    if (!featureAllowed(state, route.key)) {
        AdminNotFound(state)
        return
    }
    key(state.session, route) {
        when (route.key) {
            "space-settings" -> AdminSettings(state, route.space.orEmpty())
            "agents" -> AdminAgents(state, route.id)
            "authorize" -> AdminApproval(state, route.id.orEmpty())
            "webhooks" -> AdminWebhooks(state)
        }
    }
}

@Composable
internal fun AdminNotFound(state: AppState) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("찾을 수 없습니다", style = MaterialTheme.typography.headlineMedium)
        AdminHint("주소가 잘못되었거나 접근할 수 없는 페이지입니다.")
        AdminButton("홈으로") { state.navigateTop(Route.Home) }
    }
}

internal class AdminAction(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                error = e.userMessage()
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun adminAction(): AdminAction {
    val scope = rememberCoroutineScope()
    return remember(scope) { AdminAction(scope) }
}

@Composable
internal fun AdminPage(title: String, narrow: Boolean = false, action: @Composable () -> Unit, body: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val small = maxWidth < 760.dp
        Column(
            Modifier.widthIn(max = if (narrow) 760.dp else 1040.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(if (small) 16.dp else 32.dp, if (small) 20.dp else 32.dp),
        ) {
            FlowRow(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.heightIn(min = if (small) 34.dp else 39.dp).wrapContentHeight(),
                    fontSize = if (small) 26.sp else 30.sp, fontWeight = FontWeight.Bold, lineHeight = 39.sp)
                action()
            }
            body()
            Spacer(Modifier.height(64.dp))
        }
    }
}

@Composable
internal fun AdminSection(title: String, body: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AdminLabel(title)
        body()
    }
}

@Composable
internal fun AdminLabel(text: String) {
    Text(text, Modifier.heightIn(min = 17.dp).wrapContentHeight(), fontSize = 13.sp, lineHeight = 17.sp,
        letterSpacing = .26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun AdminHint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.heightIn(min = 21.dp).wrapContentHeight(), color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp, lineHeight = 20.8.sp, fontWeight = FontWeight.Normal, letterSpacing = .1.sp)
}

@Composable
internal fun AdminError(action: AdminAction) {
    action.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
}

@Composable
internal fun <T> AdminLoad(handle: LoadHandle<T>, content: @Composable (T) -> Unit) {
    val web = LocalWebColors.current
    when (val result = handle.state) {
        Load.Loading -> Text("불러오는 중…", Modifier.padding(24.dp), color = web.muted)
        is Load.Ready -> content(result.value)
        is Load.Failed -> {
            val shape = RoundedCornerShape(6.dp)
            FlowRow(Modifier.fillMaxWidth().background(web.dangerBg, shape).border(1.dp, web.danger, shape)
                .padding(14.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                AdminCell(result.error.userMessage(), web.danger)
                AdminButton("다시 시도", small = true, click = handle::reload)
            }
        }
    }
}

@Composable
internal fun AdminEmpty(title: String, body: String) {
    val web = LocalWebColors.current
    Column(Modifier.fillMaxWidth().drawBehind {
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
        drawRoundRect(web.edge, cornerRadius = CornerRadius(10.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = dash))
    }.padding(16.dp, 48.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = web.muted, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(body, color = web.muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun AdminCard(padding: Int = 16, gap: Int = 8, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, LocalStatusColors.current.line),
        color = LocalWebColors.current.paper) {
        Column(Modifier.padding((padding + 1).dp), verticalArrangement = Arrangement.spacedBy(gap.dp), content = content)
    }
}

@Composable
internal fun AdminButton(
    label: String,
    enabled: Boolean = true,
    primary: Boolean = false,
    danger: Boolean = false,
    small: Boolean = false,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    click: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val border = when {
        !enabled -> LocalWebColors.current.line
        primary -> colors.primary
        danger -> colors.error
        else -> colors.outline
    }
    val shape = RoundedCornerShape(6.dp)
    val source = remember { MutableInteractionSource() }
    val hovering by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val background = when {
        !enabled -> LocalWebColors.current.surface
        enabled && hovering && primary -> androidx.compose.ui.graphics.lerp(colors.primary, colors.onSurface, .15f)
        primary -> colors.primary
        hovering && enabled -> LocalWebColors.current.wash
        else -> LocalWebColors.current.paper
    }
    Row(
        modifier.clip(shape)
            .border(if (focused) 2.dp else 1.dp, if (focused) LocalWebColors.current.focus else border, shape)
            .background(background)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = click)
            .heightIn(min = if (small) 32.dp else 36.dp).padding(horizontal = if (small) 9.dp else 13.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = when {
            !enabled -> colors.onSurfaceVariant
            primary -> colors.onPrimary
            danger -> colors.error
            else -> colors.onSurface
        }
        if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint = ink)
        Text(label, color = ink, fontSize = if (small) 13.sp else 14.sp, lineHeight = 21.sp,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@Composable
internal fun AdminField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    hint: String = "",
    multi: Boolean = false,
    mono: Boolean = false,
    showLabel: Boolean = true,
    change: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showLabel) AdminFieldLabel(label)
        BasicTextField(
            value, change,
            Modifier.fillMaxWidth().semantics { contentDescription = label }
                .border(if (focused) 2.dp else 1.dp, if (focused) LocalWebColors.current.focus else colors.outline, RoundedCornerShape(6.dp))
                .heightIn(min = if (multi) 72.dp else 37.dp).padding(horizontal = 11.dp, vertical = 7.dp)
                .wrapContentHeight(if (multi) Alignment.Top else Alignment.CenterVertically),
            singleLine = !multi,
            interactionSource = source,
            cursorBrush = SolidColor(colors.primary),
            textStyle = (if (mono) MonoStyle else MaterialTheme.typography.bodyMedium).copy(
                color = colors.onSurface, fontSize = 14.sp, lineHeight = 22.sp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty() && hint.isNotEmpty()) AdminHint(hint)
                    inner()
                }
            },
        )
    }
}

@Composable
internal fun AdminFieldLabel(label: String) {
    Text(label, Modifier.heightIn(min = 21.dp).wrapContentHeight(), color = LocalWebColors.current.muted,
        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun AdminSelect(label: String, options: Map<String, String>, value: String, modifier: Modifier = Modifier,
    enabled: Boolean = true, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
            .semantics { contentDescription = label }.clickable(enabled) { open = true }.heightIn(min = 36.dp)
            .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(options[value] ?: value, Modifier.weight(1f), fontSize = 14.sp, maxLines = 2)
            Icon(AppIcons.ExpandMore, null, Modifier.size(16.dp))
        }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 360.dp)) {
            options.forEach { (key, text) ->
                DropdownMenuItem({ Text(text, fontSize = 14.sp) }, { open = false; choose(key) })
            }
        }
    }
}

@Composable
internal fun AdminCheck(label: String, checked: Boolean, note: String = "", toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { toggle() }.padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(checked, null, Modifier.size(16.dp))
        Text(label, fontSize = 14.sp)
        if (note.isNotEmpty()) AdminHint(note)
    }
}

@Composable
internal fun AdminDialog(
    title: String,
    close: () -> Unit,
    confirm: String,
    action: AdminAction,
    danger: Boolean = false,
    cancel: String? = "취소",
    canSubmit: Boolean = true,
    submit: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog({ if (!action.busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 32.dp).widthIn(max = 520.dp)) {
            AdminCard(20, 14) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Icon(AppIcons.Close, "닫기", Modifier.size(28.dp).clickable(!action.busy, onClick = close).padding(5.dp))
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    content()
                    AdminError(action)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    if (cancel != null) AdminButton(cancel, !action.busy, click = close)
                    AdminButton(confirm, !action.busy && canSubmit, primary = !danger, danger = danger, click = submit)
                }
            }
        }
    }
}

@Composable
internal fun AdminWarning(text: String) {
    val status = LocalStatusColors.current
    val shape = RoundedCornerShape(6.dp)
    Text(text, Modifier.fillMaxWidth().background(status.warnContainer, shape).border(1.dp, status.warn, shape).padding(14.dp, 12.dp),
        fontSize = 14.sp, lineHeight = 22.sp, color = status.warn)
}

@Suppress("DEPRECATION")
@Composable
internal fun AdminCopy(value: String, label: String, done: String, report: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    AdminButton(label, small = true, icon = AppIcons.Link) {
        report(if (runCatching { clipboard.setText(AnnotatedString(value)) }.isSuccess) done
            else "복사하지 못했습니다. 직접 선택해 복사하세요.")
    }
}

@Composable
internal fun AdminSecret(title: String, value: String, description: String, token: Boolean = false, close: () -> Unit) {
    var feedback by remember { mutableStateOf("") }
    AdminDialog(title, close, "복사했습니다", adminAction(), cancel = null, submit = close) {
        AdminWarning(if (token) "이 토큰은 다시 표시되지 않습니다. 지금 복사해 안전한 곳에 보관하세요."
            else "서명 비밀은 다시 표시되지 않습니다. 지금 복사해 받는 쪽에 설정하세요.")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicTextField(value, {}, Modifier.weight(1f).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                .padding(8.dp), readOnly = true, singleLine = true,
                textStyle = MonoStyle.copy(color = MaterialTheme.colorScheme.onSurface))
            AdminCopy(value, if (token) "토큰 복사" else "비밀 복사", if (token) "토큰을 복사했습니다" else "서명 비밀을 복사했습니다") {
                feedback = it
            }
        }
        if (feedback.isNotBlank()) AdminHint(feedback)
        AdminHint(description)
    }
}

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
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.common.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class LibraryAction(private val scope: CoroutineScope) {
    val operation = LibraryOperation()
    var pending by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    fun run(block: suspend () -> Unit) {
        if (pending) return
        pending = true
        error = null
        scope.launch {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.userMessage()
            } finally {
                pending = false
            }
        }
    }
}

@Composable
internal fun libraryAction(): LibraryAction {
    val scope = rememberCoroutineScope()
    return remember { LibraryAction(scope) }
}

@Composable
internal fun LibraryButton(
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

@Composable
internal fun LibraryActions(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        content()
    }
}

@Composable
internal fun LibraryPanel(modifier: Modifier = Modifier, selected: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(modifier.fillMaxWidth().border(1.dp, color, RoundedCornerShape(10.dp)).padding(17.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun LibraryDialog(
    title: String,
    close: () -> Unit,
    width: Int = 600,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(horizontal = 16.dp).widthIn(max = width.dp).fillMaxWidth().fillMaxHeight(.9f).wrapContentHeight(),
            shape = RoundedCornerShape(12.dp)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(20.dp, 16.dp, 20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    IconButton(close, Modifier.size(32.dp)) { Icon(AppIcons.Close, "닫기", Modifier.size(16.dp)) }
                }
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(20.dp, 8.dp, 20.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
                if (footer != null) {
                    HorizontalDivider()
                    Box(Modifier.fillMaxWidth().padding(20.dp, 12.dp, 20.dp, 16.dp), contentAlignment = Alignment.CenterEnd) {
                        footer()
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibraryHint(text: String, small: Boolean = false) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = if (small) 13.sp else 15.sp,
        lineHeight = if (small) 20.8.sp else 24.sp)
}

@Composable
internal fun LibraryError(action: LibraryAction) {
    action.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
internal fun LibraryHeading(title: String) {
    Text(title, fontSize = 30.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold)
}

internal fun libraryLabel(builtIn: Boolean, scope: String) =
    (if (builtIn) "기본 제공" else "사용자 정의") + " · " + if (scope == "global") "모든 스페이스" else "현재 스페이스"

@Composable
internal fun LibraryScope(scope: String, mutable: Boolean, busy: Boolean, choose: (String) -> Unit) {
    val labels = mapOf("space" to "현재 스페이스", "global" to "모든 스페이스")
    val label = labels.getValue(scope)
    if (!mutable) {
        LibraryHint("사용 범위 · $label", true)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("사용 범위", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Box {
            LibraryButton("$label  ▾", enabled = !busy) { expanded = true }
            DropdownMenu(expanded, { expanded = false }) {
                labels.forEach { (id, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { expanded = false; choose(id) })
                }
            }
        }
    }
}

internal data class LibraryContext(val app: AppState, val space: ClientSpace) {
    val store get() = app.store
    val slug get() = space.slug
    val editable get() = space.canEdit
    fun canEdit(builtIn: Boolean, scope: String) = editable && !builtIn && (scope == "space" || app.owner)
    fun open(id: String? = null) = app.navigate(Route.Feature("lifecycles", slug, id))
    fun board(id: String) = app.navigate(Route.Feature("board", slug, id))
}

@Composable
fun LibraryScreen(state: AppState, route: Route.Feature) {
    if (state.isLocal) {
        val title = when (route.key) {
            FeatureKeys.TEMPLATES -> "템플릿"
            FeatureKeys.BOARD -> "문서 보드"
            else -> "라이프사이클"
        }
        WebPage(title) {
            WebEmptyState("서버 로그인이 필요합니다.", "로컬 샘플에서는 이 기능을 사용할 수 없습니다.") {
                WebButton("돌아가기", { if (state.canGoBack) state.back() else state.navigateTop(Route.Home) })
                WebButton("서버에 로그인", { state.navigate(Route.Login) }, kind = ButtonKind.PRIMARY)
            }
        }
        return
    }
    val slug = route.space ?: state.currentSpace
    if (slug == null) {
        ErrorBox(state.spacesError ?: "스페이스를 찾을 수 없습니다.", { state.launch { state.refreshSpaces() } })
        return
    }
    val loaded = rememberLoad(state.session, slug) { state.store.spaceOverview(slug).space }
    LoadContent(loaded) { space ->
        if (space.slug != slug) {
            LaunchedEffect(space.slug) { state.replace(route.copy(space = space.slug)) }
        } else key(state.session, route) {
            val context = LibraryContext(state, space)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                if (route.key == "templates") LibraryTemplates(context) else LibraryLifecycles(context, route)
            }
        }
    }
}

@Composable
internal fun LibraryPage(top: Int, scroll: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.widthIn(max = 1040.dp).fillMaxWidth()) {
        val inset = if (maxWidth < 720.dp) 16.dp else 32.dp
        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(lineHeightStyle = lines)) {
            Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(inset, top.dp, inset, 64.dp), content = content)
        }
    }
}

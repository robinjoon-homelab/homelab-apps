package xyz.robinjoon.agentdocs.client.ui.space

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.features.rememberCopyLink
import xyz.robinjoon.agentdocs.client.ui.home.HomeSpaceIcon
import xyz.robinjoon.agentdocs.client.ui.theme.*

@Composable
fun SpaceScreen(state: AppState, slug: String) {
    val detail = rememberLoad(slug, state.session, state.space(slug)) { state.store.spaceOverview(slug) }
    WebPage(null) {
        LoadContent(detail) { overview ->
            if (overview.space.slug != slug) {
                LaunchedEffect(overview.space.slug) { state.replace(Route.Space(overview.space.slug)) }
            } else {
                SpaceContent(state, overview)
            }
        }
    }
}

@Composable
private fun SpaceContent(state: AppState, overview: SpaceOverview) {
    val space = overview.space
    val slug = space.slug
    LaunchedEffect(state.session, slug) { state.refreshDocuments(slug) }
    val docs = state.documents[slug]
    val problem = state.documentErrors[slug]
    val editable = space.canEdit
    val create: @Composable () -> Unit = {
        WebButton("새 문서", { state.newDocument = NewDocumentRequest(slug) }, kind = ButtonKind.PRIMARY, icon = AppIcons.Add)
    }
    SpaceHeader(state, overview) {
        if (editable && !docs.isNullOrEmpty() && problem == null) create()
        if (featureAllowed(state, FeatureKeys.SPACE_SETTINGS)) {
            WebButton("설정", { state.navigate(Route.Feature(FeatureKeys.SPACE_SETTINGS, slug)) }, icon = AppIcons.Settings)
        }
    }
    if (editable && !state.owner) SpaceTrash(state, slug)
    when {
        problem != null -> ErrorBox(problem, { state.launch { state.refreshDocuments(slug) } })
        docs == null -> LoadingBox()
        docs.isEmpty() -> WebEmptyState(
            "아직 문서가 없습니다",
            if (editable) "새 문서를 만들어 이 스페이스에 쓰세요." else "참여 중인 스페이스에 아직 문서가 없습니다.",
        ) {
            if (editable) create()
            // Everyone manages their own agent connections, as on the web's empty space.
            WebButton("에이전트 연결", { state.navigate(Route.Feature(FeatureKeys.AGENTS)) }, icon = AppIcons.Agent)
        }
        else -> SpaceColumns(state, space, recentDocuments(docs))
    }
    if (docs.isNullOrEmpty() || problem != null) SpaceActivity(state, slug, docs.orEmpty())
}

@Composable
private fun SpaceHeader(state: AppState, overview: SpaceOverview, actions: @Composable RowScope.() -> Unit) {
    val space = overview.space
    val narrow = LocalShell.current.maxWidth < 640.dp
    Column(Modifier.fillMaxWidth().padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HomeSpaceIcon(space.name, 36)
            Column(Modifier.weight(1f)) {
                Text(space.name, Modifier.heightIn(min = 39.dp), fontSize = if (narrow) 26.sp else 30.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold)
                if (space.description.isNotEmpty()) {
                    Text(space.description, Modifier.padding(top = 4.dp).heightIn(min = 24.dp), color = LocalWebColors.current.muted, fontSize = 15.sp)
                }
            }
            if (!narrow) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
        if (narrow) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        if (overview.links.isNotEmpty()) SpaceLinks(state, overview.links)
    }
}

@Composable
private fun SpaceLinks(state: AppState, links: List<SpaceHomeLink>) {
    val uri = LocalUriHandler.current
    val copy = rememberCopyLink()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        links.forEach { link ->
            val href = link.href
            if (link.kind == "local_path") {
                WebButton("${link.value}  복사", {
                    state.message(if (copy(link.value)) "경로를 복사했습니다" else "복사하지 못했습니다")
                }, small = true, icon = AppIcons.Folder)
            } else if (href != null) {
                val kind = when (link.kind) {
                    "github_organization" -> "GitHub 조직"
                    "github_repository" -> "GitHub 저장소"
                    else -> "URL"
                }
                WebButton("$kind  ${link.value}", {
                    runCatching { uri.openUri(href) }.onFailure { state.message("외부 링크를 열 수 없습니다.") }
                }, small = true, icon = AppIcons.Link)
            }
        }
    }
}

internal fun recentDocuments(items: List<ClientSummary>) = items.sortedByDescending { it.updatedAt }.take(8)

@Composable
private fun SpaceColumns(state: AppState, space: ClientSpace, docs: List<ClientSummary>) {
    val narrow = LocalShell.current.maxWidth <= 900.dp
    val attention: @Composable () -> Unit = {
        OpenComments(state, space, docs)
        SpaceActivity(state, space.slug, docs)
    }
    if (narrow) {
        SpaceRecent(state, docs)
        Spacer(Modifier.height(32.dp))
        attention()
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(3f)) { SpaceRecent(state, docs) }
            Column(Modifier.weight(2f)) { attention() }
        }
    }
}

@Composable
private fun SpaceRecent(state: AppState, docs: List<ClientSummary>) {
    WebSectionTitle("최근 문서")
    val narrow = LocalShell.current.maxWidth <= 640.dp
    WebList {
        docs.forEachIndexed { index, doc ->
            WebListRow(last = index == docs.lastIndex, onClick = { state.navigate(state.documentRoute(doc)) }) {
                val title: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier.heightIn(min = 46.dp), verticalArrangement = Arrangement.Center) {
                        Text(doc.title.ifEmpty { doc.path }, Modifier.padding(bottom = 4.dp), fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                            lineHeight = 24.sp, maxLines = if (narrow) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
                        MutedSmall(doc.path, maxLines = if (narrow) Int.MAX_VALUE else 1)
                    }
                }
                if (narrow) Column {
                    title(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { DocumentMeta(state, doc) }
                }
                else {
                    title(Modifier.weight(1f))
                    DocumentMeta(state, doc)
                }
            }
        }
    }
}

@Composable
private fun RowScope.DocumentMeta(state: AppState, doc: ClientSummary) {
    if (doc.updatedBy.isNotBlank()) {
        Box(Modifier.widthIn(max = 255.dp)) { SpaceActor(state, doc.updatedBy, doc.updatedByLogin, doc.updatedByAgent) }
    }
    WebBadge(statusLabel(doc.status), badgeToneForStatus(doc.status))
    Box(Modifier.widthIn(min = 56.dp), contentAlignment = Alignment.CenterEnd) {
        MutedSmall(relativeTime(doc.updatedAt))
    }
}

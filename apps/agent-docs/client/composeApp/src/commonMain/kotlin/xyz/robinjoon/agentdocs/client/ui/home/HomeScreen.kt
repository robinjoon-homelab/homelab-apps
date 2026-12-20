package xyz.robinjoon.agentdocs.client.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.*

@Composable
fun HomeScreen(state: AppState) {
    val spaces = rememberLoad(state.session, state.spaces) {
        val listed = state.spaces.ifEmpty { state.store.home() }
        // 생성일로 정렬해야 하는 서버 스페이스만 원본 목록을 다시 읽는다.
        if (!state.isLocal && listed.any { it.id.isNotEmpty() && it.lastActivityAt == null }) {
            state.store.homeByActivity()
        } else listed.sortedByDescending { it.lastActivityAt }
    }
    val create: @Composable RowScope.() -> Unit = {
        WebButton("새 스페이스", { state.newSpaceRequested = true }, kind = ButtonKind.PRIMARY, icon = AppIcons.Add)
    }
    WebPage(null) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 24.dp).heightIn(min = 39.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("홈", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 39.sp)
            if (state.owner && !spaces.value.isNullOrEmpty()) create()
        }
        if (state.isLocal) {
            ConnectionBanner(state)
            Spacer(Modifier.height(24.dp))
        }
        LoadContent(spaces) { items ->
            when {
                items.isNotEmpty() -> HomeSections(state, items)
                state.owner -> WebEmptyState("아직 스페이스가 없습니다", "스페이스를 만들어 문서를 모으세요.", actions = create)
                else -> WebEmptyState("참여 중인 스페이스가 없습니다", "소유자에게 초대를 요청한 뒤 GitHub로 다시 로그인하세요.")
            }
        }
    }
    if (state.newSpaceRequested && state.owner) NewSpaceDialog(state) { state.newSpaceRequested = false }
    DisposableEffect(state) { onDispose { state.newSpaceRequested = false } }
}

@Composable
private fun HomeSections(state: AppState, items: List<ClientSpace>) {
    val (archived, active) = items.partition { it.archived }
    val recent = rememberLoad(state.session) { state.store.recent() }
    val favorites = rememberLoad(state.session) { state.store.favorites() }
    WebSectionTitle("내 스페이스", Modifier.padding(bottom = 3.dp))
    if (active.isEmpty()) MutedSmall("모든 스페이스를 보관했습니다. 아래에서 열거나 새 스페이스를 만드세요.")
    else SpaceCards(state, active)
    WebSectionTitle("최근 본 문서", Modifier.padding(top = 32.dp))
    LoadContent(recent) { PersonalDocuments(state, it, "최근 본 문서가 없습니다.") }
    WebSectionTitle("즐겨찾기", Modifier.padding(top = 32.dp))
    LoadContent(favorites) { PersonalDocuments(state, it, "즐겨찾기가 없습니다.") }
    if (archived.isNotEmpty()) {
        WebSectionTitle("보관한 스페이스", Modifier.padding(top = 32.dp))
        SpaceCards(state, archived)
    }
}

@Composable
private fun SpaceCards(state: AppState, spaces: List<ClientSpace>) {
    val web = LocalWebColors.current
    AdaptiveGrid(spaces, minCellWidth = 240.dp) { space ->
        val interaction = remember { MutableInteractionSource() }
        val highlighted = interaction.collectIsHoveredAsState().value || interaction.collectIsFocusedAsState().value
        val background = if (highlighted) web.wash else if (space.archived) web.surface else web.paper
        Column(
            Modifier.fillMaxWidth().heightIn(min = 116.dp).clip(GroupShape).background(background)
                .border(1.dp, if (highlighted) web.edge else web.line, GroupShape).hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null) { state.navigate(Route.Space(space.slug)) }
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeSpaceIcon(space.name, 28)
                    Text(space.name, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = if (highlighted) web.action else web.ink,
                        textDecoration = if (highlighted) TextDecoration.Underline else null)
                }
                if (space.description.isNotEmpty()) MutedSmall(space.description)
            }
            val time = space.lastActivityAt?.let { " · " + relativeTime(it) }.orEmpty()
            MutedSmall("문서 ${space.documentCount}개$time", Modifier.padding(top = 8.dp))
        }
    }
}

internal fun homeInitial(name: String): String {
    val text = name.trim()
    if (text.isEmpty()) return "?"
    return text.take(if (text.first().isHighSurrogate()) 2 else 1).uppercase()
}

@Composable
internal fun HomeSpaceIcon(name: String, size: Int) {
    val web = LocalWebColors.current
    Box(Modifier.size(size.dp).background(web.wash, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        Text(homeInitial(name), color = web.action, fontWeight = FontWeight.Bold, fontSize = (size / 2).sp)
    }
}

@Composable
private fun PersonalDocuments(state: AppState, items: List<ClientSummary>, empty: String) {
    if (items.isEmpty()) return MutedSmall(empty)
    WebList {
        items.forEachIndexed { index, item ->
            WebListRow(last = index == items.lastIndex, onClick = { state.navigate(state.documentRoute(item)) }) {
                Column(Modifier.heightIn(min = 46.dp), verticalArrangement = Arrangement.Center) {
                    Text(item.title.ifEmpty { item.path }, modifier = Modifier.padding(bottom = 4.dp), fontSize = 15.sp, lineHeight = 24.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    MutedSmall("${state.space(item.space)?.name ?: item.space} · ${item.path}", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ConnectionBanner(state: AppState) {
    if (!state.isLocal) return
    val colors = LocalStatusColors.current
    Surface(color = colors.warnContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val fallback = state.sessionCheck.localFallback
            Column(Modifier.weight(1f)) {
                Text("로컬 샘플을 보고 있습니다", style = MaterialTheme.typography.titleSmall, color = colors.warn)
                Text(
                    if (fallback) {
                        "저장된 로그인을 확인하지 못해 로컬 샘플을 열었습니다. 여기에 쓴 문서는 이 기기에만 저장되고 서버로 올라가지 않습니다."
                    } else {
                        "문서는 이 기기에만 저장됩니다. 서버에 로그인하면 웹과 같은 스페이스를 엽니다."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (fallback) {
                Button(onClick = state::recheckSession) { Text("다시 확인") }
            } else {
                Button(onClick = { state.navigate(Route.Login) }) { Text("서버에 로그인") }
            }
        }
    }
}

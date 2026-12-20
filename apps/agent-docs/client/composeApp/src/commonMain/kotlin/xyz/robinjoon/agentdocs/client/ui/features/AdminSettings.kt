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
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.*

@Composable
internal fun AdminSettings(state: AppState, slug: String) {
    val load = rememberLoad(slug) { state.store.adminSpace(slug) }
    val failure = (load.state as? Load.Failed)?.error?.message.orEmpty()
    if ("찾을 수 없" in failure || "접근 권한" in failure) {
        AdminNotFound(state)
        return
    }
    AdminLoad(load) { initial ->
        if (slug != initial.slug) {
            LaunchedEffect(initial.slug) { state.replace(Route.Feature("space-settings", initial.slug)) }
            return@AdminLoad
        }
        var space by remember(initial) { mutableStateOf(initial) }
        val docs = rememberLoad(slug) { state.store.documents(slug) }
        val saved: (AdminSpace, String) -> Unit = { result, message ->
            space = result
            state.message(message)
            state.launch { state.refreshSpaces() }
            if (result.slug != slug) state.replace(Route.Feature("space-settings", result.slug))
        }
        AdminPage("스페이스 설정", narrow = true, action = {
            AdminButton("${space.name}(으)로") { state.navigate(Route.Space(space.slug)) }
        }) {
            AdminSection("일반") { General(state, space, saved) }
            AdminSection("에이전트 지침 문서") { Guide(state, space, docs, saved) }
            AdminSection("GitHub 기본 저장소") { Repository(state, space, saved) }
            AdminSection("멤버") { AdminMembers(state, space.id) }
            AdminSection("이 스페이스를 허용한 연결") { SpaceConnections(state, space.id) }
            AdminSection("휴지통") { AdminTrash(state, slug, docs::reload) }
            AdminSection("보관") { Archive(state, space, saved) }
        }
    }
}

private typealias Saved = (AdminSpace, String) -> Unit

@Composable
private fun General(state: AppState, space: AdminSpace, saved: Saved) {
    var draft by remember(space.id, space.slug) { mutableStateOf(space) }
    val action = adminAction()
    AdminCard(16, 14) {
        AdminField("이름", draft.name) { draft = draft.copy(name = it) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AdminField("슬러그", draft.slug, mono = true) { draft = draft.copy(slug = it) }
            Text("슬러그를 바꿔도 이전 주소(/s/${space.slug})는 새 주소로 계속 연결됩니다.",
                Modifier.heightIn(min = 19.dp).wrapContentHeight(),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 19.sp)
        }
        AdminField("설명", draft.description, multi = true) { draft = draft.copy(description = it) }
        Links(draft.links) { draft = draft.copy(links = it) }
        AdminError(action)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            AdminButton("저장", !action.busy, primary = true) {
                action.run { saved(state.store.saveAdminSpace(space, draft), "스페이스 설정을 저장했습니다") }
            }
        }
    }
}

private val linkLabels = mapOf("github_repository" to "GitHub 저장소", "github_organization" to "GitHub 조직",
    "local_path" to "로컬 경로", "url" to "URL")

@Composable
private fun Links(links: List<AdminLink>, change: (List<AdminLink>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AdminFieldLabel("외부 링크")
        if (links.isEmpty()) AdminHint("외부 링크가 없습니다.", Modifier.padding(top = 9.dp, bottom = 13.dp))
        links.forEachIndexed { index, link ->
            fun replace(value: AdminLink) = change(links.toMutableList().apply { set(index, value) })
            val hint = when (link.kind) {
                "github_repository" -> "owner/repo"
                "github_organization" -> "organization"
                "local_path" -> "/Users/me/projects/agent-docs (pwd 결과)"
                else -> "https://example.com"
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 440.dp
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    AdminSelect("링크 종류", linkLabels, link.kind, if (compact) Modifier.fillMaxWidth() else Modifier.width(150.dp)) {
                        replace(link.copy(kind = it))
                    }
                    AdminField("링크 값", link.value, Modifier.weight(1f), hint, showLabel = false) { replace(link.copy(value = it)) }
                    Icon(AppIcons.Close, "링크 삭제", Modifier.size(30.dp).clickable {
                        change(links.toMutableList().apply { removeAt(index) })
                    }.padding(8.dp))
                }
            }
        }
        AdminButton("링크 추가", small = true, icon = AppIcons.Add) { change(links + AdminLink("github_repository", "")) }
    }
}

@Composable
private fun Guide(state: AppState, space: AdminSpace, docs: LoadHandle<List<ClientSummary>>, saved: Saved) {
    val guide = space.agentGuide
    var chosen by remember(guide, space.agentGuideIssue) { mutableStateOf(guide?.documentId.orEmpty()) }
    val action = adminAction()
    fun save(id: String?) {
        action.run {
            val result = state.store.setAdminGuide(space.slug, id)
            chosen = result.agentGuide?.documentId.orEmpty()
            saved(result, if (id == null) "지침 문서 지정을 해제했습니다" else "지침 문서를 지정했습니다")
        }
    }
    AdminHint("작성 규칙, 용어, 템플릿을 담은 문서를 지정하면 에이전트가 MCP 연결 안내와 spaces_list·spaces_resolve, docs_read 응답에서 이 문서를 먼저 읽으라는 안내를 받습니다.",
        Modifier.padding(vertical = 4.dp))
    guide?.let {
        Text("현재 지침: ${it.title}  ${it.path}", Modifier.clickable { state.navigate(Route.Document(it.documentId)) },
            color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
    }
    space.agentGuideIssue?.let {
        Text(if (it == "trashed") "지정한 지침 문서가 휴지통에 있어 에이전트에게 안내하지 않습니다. 복원하거나 다른 문서를 지정하세요."
            else "지정한 지침 문서를 찾을 수 없어 에이전트에게 안내하지 않습니다. 삭제되었거나 다른 스페이스로 옮겨졌습니다. 다른 문서를 지정하세요.",
            color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
    }
    AdminLoad(docs) { list ->
        val options = mapOf("" to "지침 문서 없음") + list.associate { it.id to if (it.title.isBlank()) it.path else "${it.title} (${it.path})" }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminSelect("지침 문서", options, chosen, Modifier.weight(1f)) { chosen = it }
            AdminButton("지정", !action.busy && chosen.isNotEmpty() && chosen != guide?.documentId, small = true) { save(chosen) }
            AdminButton("해제", !action.busy && (guide != null || space.agentGuideIssue != null), small = true) { save(null) }
        }
    }
    AdminError(action)
}

@Composable
private fun Repository(state: AppState, space: AdminSpace, saved: Saved) {
    val repositories = space.links.filter { it.kind == "github_repository" }.map { it.value }
    var chosen by remember(space.links, space.defaultRepository) { mutableStateOf(space.defaultRepository.orEmpty()) }
    val action = adminAction()
    when (repositories.size) {
        0 -> AdminHint("연결한 GitHub 저장소가 없어 문서의 짧은 참조를 링크하지 않습니다. 일반 탭에서 저장소를 연결하세요.",
            Modifier.padding(top = 3.dp))
        1 -> AdminHint("연결한 저장소가 하나라 짧은 참조는 ${repositories.first()}로 링크합니다. 파일 경로는 기본 브랜치(HEAD)로 엽니다.")
        else -> {
            val effective = space.defaultRepository?.takeIf { it in repositories } ?: "링크하지 않음"
            AdminHint("저장소를 여럿 연결하면 고른 기본 저장소가 있을 때만 짧은 참조를 링크합니다. 파일 경로는 기본 브랜치(HEAD)로 엽니다. 지금: $effective")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminSelect("기본 저장소", mapOf("" to "선택 안 함") + repositories.associateWith { it }, chosen, Modifier.weight(1f)) { chosen = it }
                AdminButton("저장", !action.busy && chosen != space.defaultRepository.orEmpty(), small = true) {
                    val target = chosen.takeIf { it.isNotBlank() }
                    action.run {
                        saved(state.store.setAdminRepository(space.slug, target), if (target == null) "기본 레포 선택을 해제했습니다" else "기본 레포를 저장했습니다")
                    }
                }
            }
            AdminError(action)
        }
    }
}

@Composable
private fun SpaceConnections(state: AppState, id: String) {
    val list = rememberLoad { state.store.adminConnections() }
    val accounts = rememberLoad { state.store.adminAccounts() }
    AdminLoad(accounts) { available ->
        AdminLoad(list) { all ->
            SpaceSessions(state, id, available, all)
        }
    }
}

@Composable
internal fun SpaceSessions(state: AppState, id: String, accounts: List<AdminAccount>, all: List<AdminConnection>) {
    val now = adminNow()
    val shown = all.filter { it.active(now) }.mapNotNull { connection ->
        accountFor(accounts, connection)?.spaces?.get(id)?.let { connection to it }
    }
    if (shown.isEmpty()) AdminHint("이 스페이스를 허용한 연결이 없습니다.")
    else AdminCard(12) {
        shown.forEach { (item, scope) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    AdminCell(item.clientHost ?: item.name, bold = true)
                    AdminHint(if (item.clientHost == null) item.kindLabel else "${item.name} · ${item.kindLabel}")
                }
                Expiry(item, now, compact = true)
                Tag(scopeLabels[scope].orEmpty())
            }
        }
    }
    Text("에이전트 연결 관리 →", Modifier.clickable { state.navigate(Route.Feature("agents")) },
        color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
}

@Composable
private fun Archive(state: AppState, space: AdminSpace, saved: Saved) {
    val archived = space.archivedAt != null
    val action = adminAction()
    AdminHint(if (archived) "보관한 스페이스입니다. 목록과 에이전트의 스페이스 찾기에 다시 나오게 하려면 보관을 해제하세요."
        else "보관하면 스페이스 목록과 에이전트의 스페이스 찾기에서 빠집니다. 문서는 그대로 남고 주소로 열리며, 권한이 있는 전체 검색·제목 찾기에는 계속 나옵니다.")
    AdminButton(if (archived) "보관 해제" else "스페이스 보관", !action.busy) {
        action.run {
            saved(state.store.archiveAdminSpace(space.slug, !archived), if (archived) "스페이스를 보관 해제했습니다" else "스페이스를 보관했습니다")
        }
    }
    AdminError(action)
}

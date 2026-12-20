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
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.robinjoon.agentdocs.client.editor.media.decodeMedia

private val roles = mapOf("editor" to "편집자", "commenter" to "댓글 작성자")

@Composable
internal fun AdminMembers(state: AppState, space: String) {
    val members = rememberLoad(space) { state.store.adminMembers(space) }
    var login by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("editor") }
    var conflict by remember { mutableStateOf<String?>(null) }
    var revoke by remember { mutableStateOf<AdminMember?>(null) }
    val action = adminAction()
    fun change(operation: suspend () -> Unit) {
        action.run {
            conflict = null
            try {
                operation()
            } catch (e: ClientConflict) {
                conflict = e.membershipId
                action.error = "이미 초대한 멤버입니다. 아래에서 역할을 변경하세요."
            } finally {
                members.reload()
            }
        }
    }
    AdminHint("GitHub 로그인으로 초대합니다. 메일이나 수락 링크는 보내지 않습니다. 대상자가 GitHub로 다시 로그인하면 이 스페이스에 참여합니다.",
        Modifier.padding(vertical = 3.dp))
    AdminCard(16, 14) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("GitHub 로그인", Modifier.heightIn(min = 24.dp).wrapContentHeight(), fontSize = 15.sp)
            AdminField("GitHub 로그인", login, showLabel = false) { login = it.take(39) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("역할", Modifier.heightIn(min = 24.dp).wrapContentHeight(), fontSize = 15.sp)
            AdminSelect("역할", roles, role) { role = it }
        }
        AdminHint("편집자는 문서 편집·이동·휴지통과 댓글을, 댓글 작성자는 읽기와 댓글을 할 수 있습니다. 연결 승인과 영구 삭제는 소유자만 합니다.")
        AdminButton("초대", !action.busy, primary = true) {
            if (login.isBlank()) {
                action.error = "GitHub 로그인을 입력하세요."
                return@AdminButton
            }
            change {
                state.store.inviteAdminMember(space, login, role)
                login = ""
            }
        }
    }
    AdminError(action)
    AdminLoad(members) { list ->
        if (list.isEmpty()) AdminHint("초대한 멤버가 없습니다.")
        else AdminCard(12) {
            list.forEach { member ->
                key(member.id) {
                    MemberRow(state, member, member.id == conflict, !action.busy,
                        { role -> change { state.store.changeAdminMember(member.id, role) } }, { revoke = member })
                }
            }
        }
    }
    revoke?.let { member ->
        AdminDialog("접근 회수", { revoke = null }, "접근 회수", action, danger = true, submit = {
            revoke = null
            change { state.store.revokeAdminMember(member.id) }
        }) { Text("@${member.login}의 이 스페이스 접근을 회수할까요?") }
    }
}

@Composable
private fun MemberRow(state: AppState, member: AdminMember, conflict: Boolean, enabled: Boolean,
    choose: (String) -> Unit, revoke: () -> Unit) {
    val avatar by produceState<ImageBitmap?>(null, member.avatarUrl) {
        value = try {
            val bytes = state.store.adminAvatar(member)
            withContext(Dispatchers.Default) { decodeMedia(bytes) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        avatar?.let { Image(it, null, Modifier.size(28.dp)) } ?: Icon(AppIcons.Account, null, Modifier.size(28.dp))
        Column(Modifier.widthIn(min = 110.dp).weight(1f)) {
            AdminCell("@${member.login}", bold = true)
            if (conflict) Tag("기존 초대 · 아래에서 역할을 변경하세요")
            AdminHint(if (member.state == "pending") "첫 로그인 대기" else "참여 중")
        }
        AdminSelect("${member.login} 역할", roles, member.role, Modifier.width(126.dp), enabled, choose)
        AdminButton("접근 회수", enabled, small = true, click = revoke)
    }
}

@Composable
internal fun AdminTrash(state: AppState, slug: String, refreshGuide: () -> Unit) {
    val trash = rememberLoad(slug) { state.store.adminTrash(slug) }
    val action = adminAction()
    var deleting by remember { mutableStateOf<AdminTrashItem?>(null) }
    fun update(item: AdminTrashItem, destroy: Boolean) {
        action.run {
            if (destroy) state.store.destroy(item.id) else state.store.untrash(item.id)
            trash.reload()
            refreshGuide()
            state.message("'${item.title}' 문서를 ${if (destroy) "영구 삭제" else "복원"}했습니다")
            state.refreshDocuments(slug)
        }
    }
    AdminError(action)
    AdminLoad(trash) { items ->
        if (items.isEmpty()) AdminHint("휴지통이 비어 있습니다.")
        else AdminCard(12) {
            items.forEach { item ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        AdminCell(item.title.ifEmpty { item.path }, bold = true)
                        AdminHint("${item.path} · 삭제 ${relativeTime(item.trashedAt)}")
                    }
                    AdminButton("복원", !action.busy, small = true) { update(item, false) }
                    AdminButton("영구 삭제", !action.busy, danger = true, small = true) { deleting = item }
                }
            }
        }
        deleting?.let { item ->
            val count = items.count { it.path.startsWith(item.path.trimEnd('/') + "/") }
            AdminDialog("영구 삭제", { deleting = null }, "영구 삭제", action, danger = true, submit = {
                deleting = null
                if (state.owner && item in items) update(item, true)
            }) {
                val children = if (count > 0) " 휴지통에 있는 하위 문서 ${count}개도 함께 지웁니다." else ""
                Text("‘${item.title}’ 문서와 모든 리비전·댓글을 영구 삭제합니다.$children 되돌릴 수 없습니다.")
                Text("삭제 전에 스페이스 내보내기", Modifier.clickable { state.navigate(Route.Feature("data")) },
                    color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            }
        }
    }
}

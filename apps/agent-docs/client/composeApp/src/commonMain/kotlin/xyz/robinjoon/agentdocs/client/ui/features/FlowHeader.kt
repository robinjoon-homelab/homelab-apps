package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.editor.flow.*
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.document.DocumentMeta
import xyz.robinjoon.agentdocs.client.ui.theme.AppIcons
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

@Composable
internal fun FlowSegment(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.background(LocalWebColors.current.wash, RoundedCornerShape(8.dp)).padding(2.dp),
        verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
internal fun FlowTab(text: String, active: Boolean, icon: String? = null, enabled: Boolean = true,
    compact: Boolean = false, select: () -> Unit) {
    val web = LocalWebColors.current
    val color = if (active) web.ink else web.muted
    Row(Modifier.height(if (compact) 24.dp else 27.dp).clip(RoundedCornerShape(6.dp))
        .background(if (active) web.paper else Color.Transparent).clickable(enabled, role = Role.Tab, onClick = select)
        .padding(horizontal = if (compact) 9.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) FlowGlyph(icon, color)
        Text(text, fontSize = if (compact) 12.sp else 13.sp, lineHeight = 18.sp, color = color,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
internal fun FlowHeader(session: FlowSession, favorite: Boolean?, toggleFavorite: () -> Unit, showMetadata: () -> Unit) = with(session) {
    val web = LocalWebColors.current
    val copy = rememberCopyLink()
    var menu by remember { mutableStateOf(false) }
    val writable = document.editable && !busy && !conflict
    val path = document.path.replace("/", " / ")
    val dark = web.paper.luminance() < .5f
    val blue = if (dark) Color(0xffa9c6ff) else Color(0xff1f3f8f)
    val blueBg = if (dark) Color(0xff202e46) else Color(0xffeef3fe)
    Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 10.dp, bottom = 12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val available = maxWidth
            Row(Modifier.horizontalScroll(rememberScrollState()).widthIn(min = available).heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text((app.space(document.space)?.name ?: document.space) + "  ·  " + path + "  · 리비전 " + document.revision,
                    Modifier.clickable { app.navigate(Route.Space(document.space)) }, color = web.muted, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                if (document.editable) FlowSegment {
                    FlowTab("보기", !editing, "eye", writable) { setMode(false) }
                    FlowTab("편집", editing, "edit", writable) { setMode(true) }
                }
                StatusControl(session, writable)
                if (document.editable) {
                    val saved = !dirty && !saving && !conflict
                    Text(when {
                        conflict -> "저장 충돌"
                        saving -> "저장 중"
                        dirty -> "저장"
                        else -> "✓ 저장됨"
                    }, Modifier.clickable(enabled = writable && dirty && !saving) { coroutine.launch { save() } },
                        color = if (saved) web.ok else web.warn, fontSize = 12.sp)
                }
                WebButton("기록", { app.navigate(Route.History(document.id)) }, small = true, kind = ButtonKind.GHOST, icon = AppIcons.History)
                WebButton("링크 복사", {
                    val url = app.webUrl("/s/" + document.space + "/d/" + document.id + query())
                    app.message(if (url != null && copy(url)) "링크를 복사했습니다." else "링크를 복사하지 못했습니다.")
                }, small = true, kind = ButtonKind.GHOST, icon = AppIcons.Link)
                if (document.editable || favorite != null) Box {
                    Text("⋯", Modifier.clickable { menu = true }.padding(horizontal = 8.dp).semantics { contentDescription = "문서 메뉴" }, color = web.muted)
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        if (document.editable) DropdownMenuItem(text = { Text("문서 정보") }, enabled = writable, onClick = {
                            menu = false
                            showMetadata()
                        })
                        favorite?.let { on ->
                            DropdownMenuItem(text = { Text(if (on) "즐겨찾기 해제" else "즐겨찾기 추가") }, onClick = {
                                menu = false
                                toggleFavorite()
                            })
                        }
                    }
                }
            }
        }
        Text(document.title, Modifier.padding(vertical = 8.dp).clickable(writable) { showMetadata() },
            color = web.ink, fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()).heightIn(min = 23.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.background(blueBg, CircleShape).padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FlowGlyph("flow", blue)
                Text("화면 흐름 문서", fontWeight = FontWeight.SemiBold, color = blue, fontSize = 12.sp, lineHeight = 19.sp)
            }
            Row(Modifier.clickable(writable) { showMetadata() }, horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("태그", color = web.muted, fontSize = 13.sp)
                document.tags.forEach { tag ->
                    Text(tag, Modifier.background(web.wash, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp),
                        color = web.ink, fontSize = 12.sp, lineHeight = 19.sp)
                }
                if (document.tags.isEmpty()) Text("쉼표로 구분", fontSize = 13.sp, color = web.muted)
            }
            Row(Modifier.clickable(writable) { showMetadata() }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("담당", fontSize = 13.sp, color = web.muted)
                Text(document.assignee ?: "GitHub 로그인", Modifier.widthIn(max = if (document.assignee == null) 50.dp else 150.dp),
                    maxLines = 1, overflow = TextOverflow.Clip, fontSize = 13.sp, color = if (document.assignee == null) web.muted.copy(alpha = .65f) else web.ink)
            }
            val count = remember(blocks) { blocks.models("annotation").count { it.design.str("enabled") != "false" } }
            Text("화면 " + screens.size + " · 설명 붙은 요소 " + count, fontSize = 13.sp, color = web.muted)
        }
    }
}

private val labels = mapOf("draft" to "초안", "in_review" to "리뷰 중", "confirmed" to "확정", "archived" to "보관")

@Composable
private fun StatusControl(session: FlowSession, writable: Boolean) = with(session) {
    var dropdown by remember { mutableStateOf(false) }
    val web = LocalWebColors.current
    val (bg, color) = when (document.status) {
        "in_review" -> web.warnBg to web.warn
        "confirmed" -> web.okBg to web.ok
        "archived" -> web.archivedBg to web.archived
        else -> web.surface to web.muted
    }
    Box {
        Text(labels[document.status].orEmpty() + if (document.editable) "   ▾" else "",
            Modifier.background(bg, CircleShape).clickable(enabled = writable, role = Role.DropdownList) { dropdown = true }
                .padding(horizontal = 9.dp, vertical = 1.dp), color = color, fontSize = 12.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        DropdownMenu(dropdown, onDismissRequest = { dropdown = false }) {
            labels.forEach { (status, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    dropdown = false
                    val shown = DocumentMeta.of(document.header)
                    session.run { updateHeader(shown, shown.copy(status = status)) }
                })
            }
        }
    }
}

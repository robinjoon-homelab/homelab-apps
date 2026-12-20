package xyz.robinjoon.agentdocs.client.ui.trash

import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.*
import kotlinx.coroutines.*
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.login.LoginScreen
import xyz.robinjoon.agentdocs.client.ui.space.agentCredit
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

@OptIn(ExperimentalTestApi::class)
class TrashScreenTest {
    private val sample = ClientSummary("doc", "demo", "notes", "메모", updatedAt = "2026-12-20T12:35:00Z")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @AfterTest
    fun close() { scope.cancel() }

    private fun state(permission: String, owner: Boolean = false): AppState {
        val base = FakeSessionStore().store
        val store = object : ClientStore by base {
            override val owner = owner
            override suspend fun home() = listOf(ClientSpace("demo", "예시", permission))
            var removed = false
            override suspend fun documents(space: String, trashed: Boolean) =
                if (removed == trashed) emptyList() else listOf(sample)
            override suspend fun untrash(id: String) { removed = true }
            override suspend fun destroy(id: String) { removed = true }
        }
        return AppState(store, scope).also {
            it.sessionCheck.start()
            runBlocking { it.refreshSpaces() }
        }
    }

    @Test
    fun deletionCoversOnlyChildrenAndShowsLocalTime() {
        val items = listOf("notes", "notes/a", "notes/a/b", "notes2/a").map { sample.copy(path = it) }
        assertEquals(
            "‘메모’ 문서와 모든 리비전·댓글을 영구 삭제합니다. 휴지통에 있는 하위 문서 2개도 함께 지웁니다. 되돌릴 수 없습니다.",
            deletionDescription(sample, items),
        )
        val time = java.time.Instant.parse(sample.updatedAt).atZone(java.time.ZoneId.systemDefault())
        assertTrue(trashSubtitle(sample).contains(time.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))))
    }

    @Test
    fun editorCanRestoreButCannotDestroy() = runComposeUiTest {
        val state = state("edit")
        setContent { AgentDocsTheme { TrashScreen(state, "demo") } }
        onNodeWithText("영구 삭제").assertDoesNotExist()
        onNodeWithText("복원").performClick()
        onNodeWithText("휴지통이 비어 있습니다.").assertExists()
        assertEquals("doc", state.documents["demo"]?.single()?.id)
    }

    @Test
    fun readerCannotSeeTrash() = runComposeUiTest {
        val state = state("read")
        setContent { AgentDocsTheme { TrashScreen(state, "demo") } }
        onNodeWithText("복원").assertDoesNotExist()
        onNodeWithText("메모").assertDoesNotExist()
    }

    @Test
    fun ownerCanCancelOrConfirm() = runComposeUiTest {
        val state = state("owner", true)
        setContent { AgentDocsTheme { TrashScreen(state, "demo") } }
        onNodeWithText("영구 삭제").performClick()
        onNodeWithText("취소").performClick()
        onNodeWithText("메모").assertExists()
        onNodeWithText("영구 삭제").performClick()
        onNode(hasText("영구 삭제") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        onNodeWithText("휴지통이 비어 있습니다.").assertExists()
    }

    @Test
    fun exportNeverConfirmsDeletionAndSupportsRetry() = runComposeUiTest {
        var attempt = 0
        var deleted = false
        setContent {
            AgentDocsTheme {
                DeleteTrashDialog("삭제 확인", true, {
                    when (++attempt) {
                        1 -> false
                        2 -> error("저장 실패")
                        else -> true
                    }
                }, {}, { deleted = true })
            }
        }
        onNodeWithText("삭제 전에 스페이스 내보내기").performClick()
        onNodeWithText("스페이스를 내보냈습니다.").assertDoesNotExist()
        onNodeWithText("삭제 전에 스페이스 내보내기").performClick()
        onNodeWithText("저장 실패").assertExists()
        onNodeWithText("삭제 전에 스페이스 내보내기").performClick()
        onNodeWithText("스페이스를 내보냈습니다.").assertExists()
        assertFalse(deleted)
    }

    @Test
    fun loginHasThemeAndServerSettings() = runComposeUiTest {
        val state = state("read")
        state.themeMode = ThemeMode.LIGHT
        setContent { AgentDocsTheme(state.themeMode) { LoginScreen(state) } }
        onNodeWithText("Agent Docs").assertExists()
        onNodeWithContentDescription("다크 모드로 전환").performClick()
        onNodeWithContentDescription("라이트 모드로 전환").assertExists()
        onNodeWithContentDescription("서버 주소 설정").performClick()
        onNodeWithText("서버 주소").assertExists()
    }

    @Test
    fun agentHostAndDelegatingAccountAreVisible() {
        assertEquals("chatgpt.com · @agent-user 위임", agentCredit("Codex (chatgpt.com)", "agent-user").delegation)
        assertEquals("Claude", agentCredit("claude.ai", "team").label)
        assertNull(agentCredit("도구", "").delegation)
    }
}

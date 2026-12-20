package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.*
import org.jetbrains.skia.EncodedImageFormat
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.FakeSessionStore
import xyz.robinjoon.agentdocs.client.ui.common.Load
import xyz.robinjoon.agentdocs.client.ui.common.LoadHandle
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AdminAccountUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val spaces = listOf(
        ClientSpace("design", "기획", "edit", "a"),
        ClientSpace("project", "개발", "comment", "b"),
    )
    private val store = object : ClientStore by FakeSessionStore().store {
        override val login = "member"
        override val owner = false
        override val server = "https://docs.example"
        override suspend fun restoreSession() = SessionRestore.RESTORED
        override suspend fun home() = spaces
    }
    private val state = AppState(store, scope).also { it.sessionCheck.start() }
    private val accounts = listOf(
        AdminAccount("agent", "문서 도우미", listOf("adc_demo"), mapOf("a" to "edit", "b" to "read")),
        AdminAccount("script", "문서 검사", listOf("script:check"), mapOf("b" to "comment")),
    )
    private val session = AdminConnection("desktop", "작업용", "agent.example", "agent", "adc_demo",
        createdAt = "2026-01-01T00:00:00Z", expiresAt = "2099-01-01T00:00:00Z")
    private val sessions = listOf(
        session,
        session.copy(id = "laptop", name = "보조 기기", revokedAt = "2026-01-04T00:00:00Z"),
        session.copy(id = "check", name = "문서 검사", clientHost = null, kind = "script", clientId = null),
    )
    private val request = AdminRequest("request", AdminClient("adc_new", "문서 도우미", kind = "registered"),
        "localhost", "edit", "2099-01-01T00:00:00Z")

    private fun <T> loaded(data: T) = LoadHandle<T>().apply { state = Load.Ready(data) }

    @AfterTest
    fun stop() = scope.cancel()

    @Test
    fun onlyNewRegistrationCanExplicitlyChooseAnOAuthAccount() = runComposeUiTest {
        setContent { Column { ApprovalForm(state, request, spaces, accounts, adminAction()) } }
        onNodeWithText("새 계정 만들기").assertExists()
        onNodeWithText("전역 라이브러리 관리").assertDoesNotExist()
        onNodeWithText("문서 내용이 모델 제공자에게 전달될 수 있습니다.", substring = true).assertExists()
        onNodeWithContentDescription("에이전트 계정").performClick()
        onNodeWithText("script:check", substring = true).assertDoesNotExist()
        onNodeWithText("문서 도우미 · adc_demo").performClick()
        onNodeWithContentDescription("기획 권한").assertDoesNotExist()
        onNodeWithText("기획 · 편집, 개발 · 읽기").assertExists()
        onNodeWithContentDescription("만료 (일)").assertExists()
    }

    @Test
    fun knownClientKeepsPermissionsAndWarnsOnHostMismatch() = runComposeUiTest {
        val client = AdminClient("adc_demo", "다른 이름", "agent.example", "registered")
        val known = request.copy(client = client, redirectHost = "other.example")
        setContent { Column { ApprovalForm(state, known, spaces, accounts, adminAction()) } }
        onNodeWithContentDescription("에이전트 계정").assertDoesNotExist()
        onNodeWithText("클라이언트 ID · adc_demo").assertExists()
        onNodeWithText("돌아갈 주소(other.example)", substring = true).assertExists()
        onNodeWithText("기획 · 편집, 개발 · 읽기").assertExists()
        onNodeWithContentDescription("기획 권한").assertDoesNotExist()
    }

    @Test
    fun editingAccountAndRevokingOneSessionHaveDifferentTargets() = runComposeUiTest {
        setContent { AdminAgentContent(state, null, loaded(sessions), loaded(spaces), loaded(accounts)) }
        onAllNodesWithText("계정 권한 변경").assertCountEquals(2)
        onAllNodesWithText("연결 취소").assertCountEquals(3)
        onAllNodesWithText("계정 권한 변경")[0].performClick()
        onNodeWithText("모든 세션에 다음 요청부터 적용됩니다.", substring = true).assertExists()
        onNodeWithContentDescription("만료 (일)").assertDoesNotExist()
        onNodeWithText("취소").performClick()
        onAllNodesWithText("연결 취소")[1].assertIsNotEnabled()
        onAllNodesWithText("연결 취소")[0].performClick()
        onNodeWithText("다른 세션과 계정 권한은 유지됩니다.", substring = true).assertExists()
    }

    @Test
    fun spaceShowsOnlyActiveSessionsGrantedThatSpace() = runComposeUiTest {
        val expired = session.copy(name = "만료 세션", expiresAt = "2001-01-01T00:00:00Z")
        setContent { Column { SpaceSessions(state, "a", accounts, sessions + expired) } }
        onNodeWithText("편집").assertExists()
        onNodeWithText("작업용", substring = true).assertExists()
        onNodeWithText("보조 기기", substring = true).assertDoesNotExist()
        onNodeWithText("만료 세션", substring = true).assertDoesNotExist()
        onNodeWithText("문서 검사").assertDoesNotExist()
    }

    @Test
    fun failedAccountLookupKeepsSessionsVisibleWithoutGuessingAnAccount() = runComposeUiTest {
        val failed = LoadHandle<List<AdminAccount>>().apply { state = Load.Failed(Exception("계정 조회 실패")) }
        setContent { AdminAgentContent(state, null, loaded(sessions), loaded(spaces), failed) }
        onNodeWithText("계정 조회 실패").assertExists()
        onNodeWithText("다시 시도").assertExists()
        onNodeWithText("계정 권한 변경").assertDoesNotExist()
        onAllNodesWithText("—").assertCountEquals(3)
        onNodeWithText("desktop").assertExists()
    }

    @Test
    fun localSampleCannotOpenPersonalConnectionsOrApproval() = runComposeUiTest {
        val local = AppState(FakeSessionStore().store, scope)
        setContent {
            Column {
                AdminScreen(local, Route.Feature("agents"))
                AdminScreen(local, Route.Feature("authorize"))
            }
        }
        onAllNodesWithText("찾을 수 없습니다").assertCountEquals(2)
        onNodeWithText("스크립트 토큰 발급").assertDoesNotExist()
    }

    @Test
    fun renderAccountAndApprovalLayouts() {
        for (width in listOf(1285, 390)) {
            for (screen in listOf("agents", "authorize")) {
                val scene = ImageComposeScene(width, if (width == 390) 844 else 1212, Density(1f), Dispatchers.Unconfined) {
                    AgentDocsTheme(ThemeMode.DARK) {
                        Surface(Modifier.fillMaxSize()) {
                            if (screen == "agents") AdminAgentContent(state, null, loaded(sessions), loaded(spaces), loaded(accounts))
                            else {
                                val action = adminAction()
                                ApprovalFrame(state, action) { ApprovalForm(state, request, spaces, accounts, action) }
                            }
                        }
                    }
                }
                try {
                    repeat(5) { scene.render(it * 50_000_000L) }
                    val png = scene.render().encodeToData(EncodedImageFormat.PNG)
                    val file = File("build/ui-snapshots/admin-$screen-$width.png")
                    file.parentFile.mkdirs()
                    file.writeBytes(assertNotNull(png).bytes)
                    assertTrue(file.length() > 0)
                } finally {
                    scene.close()
                }
            }
        }
    }
}

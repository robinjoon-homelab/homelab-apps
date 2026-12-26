package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.*
import kotlinx.coroutines.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme

@OptIn(ExperimentalTestApi::class)
class NewDocumentDialogUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @AfterTest
    fun cancel() = scope.cancel()

    @Test
    fun aPathWithoutANameIsRefusedAndTheInputStays() = runComposeUiTest {
        val state = AppState(FakeSessionStore(saved = "tester").store, scope).also { it.sessionCheck.start() }
        var closed = false
        setContent { AgentDocsTheme { NewDocumentDialog(state, NewDocumentRequest("team")) { closed = true } } }
        onNodeWithContentDescription("제목").performTextInput("로그인 흐름")
        onNodeWithContentDescription("경로").performTextInput("guides/")
        onNodeWithText("문서 만들기").performClick()

        onNodeWithText("경로 끝에 문서 이름을 넣으세요. 예: guides/setup").assertExists()
        onNodeWithContentDescription("제목").assertTextEquals("로그인 흐름")
        onNodeWithContentDescription("경로").assertTextEquals("guides/")
        runOnIdle {
            assertFalse(closed)
            assertEquals(Route.Home, state.route)
        }
    }
}

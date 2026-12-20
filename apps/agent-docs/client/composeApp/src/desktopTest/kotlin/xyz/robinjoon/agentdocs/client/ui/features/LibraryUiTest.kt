package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.test.*
import kotlinx.coroutines.*
import org.jetbrains.skia.EncodedImageFormat
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.common.Load
import xyz.robinjoon.agentdocs.client.ui.common.LoadHandle
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

@OptIn(ExperimentalTestApi::class)
class LibraryUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val context = LibraryContext(AppState(FakeSessionStore().store, scope), ClientSpace("demo", "예시", "edit"))
    private val sample = LibraryTemplate("tpl", "회의록", 1, true)
    private val definition = LibraryDefinition(
        "life", "원고 작성", 2, false, "a",
        listOf(LibraryState("a", "초안", "작성 중"), LibraryState("b", "완료", "발행")),
    )
    private val list = LoadHandle<List<LibraryDefinition>>().apply { state = Load.Ready(listOf(definition)) }

    @AfterTest
    fun cancel() = scope.cancel()

    @Test
    fun localLibraryOffersLoginAndReturnWithoutRetry() = runComposeUiTest {
        val app = context.app
        app.navigateTop(Route.Feature(FeatureKeys.TEMPLATES, "local"))
        setContent { AgentDocsTheme { AppRoot(app) } }

        onNodeWithText("서버 로그인이 필요합니다.").assertExists()
        onNodeWithText("다시 시도").assertDoesNotExist()
        onNodeWithText("서버에 로그인").performClick()
        onNodeWithText("GitHub로 로그인").assertExists()
        onNodeWithContentDescription("뒤로").performClick()
        assertEquals(Route.Feature(FeatureKeys.TEMPLATES, "local"), app.route)
        onNodeWithText("돌아가기").performClick()
        assertEquals(Route.Home, app.route)

        runOnIdle {
            app.navigate(Route.Space("local"))
            app.navigate(Route.Feature(FeatureKeys.LIFECYCLES, "local"))
        }
        onNodeWithText("로컬 샘플에서는 이 기능을 사용할 수 없습니다.").assertExists()
        onNodeWithText("서버에 로그인").assertIsEnabled()
        onNodeWithText("다시 시도").assertDoesNotExist()
        onNodeWithText("돌아가기").performClick()
        assertEquals(Route.Space("local"), app.route)
    }

    @Test
    fun builtInTemplateCanBeCopiedButNotEdited() = runComposeUiTest {
        var action: TemplateAction? = null
        setContent { AgentDocsTheme { TemplateSection(context, true, listOf(sample)) { action = it } } }
        onNodeWithText("본문 편집").assertDoesNotExist()
        onNodeWithText("이 템플릿 복제").performClick()
        assertEquals(TemplateAction("copy", sample), action)
        onNodeWithText("이 템플릿으로 새 문서").performClick()
        assertEquals(TemplateAction("create", sample), action)
    }

    @Test
    fun readOnlyBoardRemainsAccessible() = runComposeUiTest {
        val reader = context.copy(space = context.space.copy(permission = "read"))
        setContent { AgentDocsTheme { Column { DefinitionList(reader, list) } } }
        onNodeWithText("정의 편집").assertDoesNotExist()
        onNodeWithText("새 정의 만들기").assertDoesNotExist()
        onNodeWithText("보드 열기").performClick()
        assertEquals(Route.Feature("board", "demo", "life"), context.app.route)
    }

    @Test
    fun blankDocumentRemainsAvailableAfterTemplateLoadFailure() = runComposeUiTest {
        setContent {
            AgentDocsTheme {
                LibraryNewDocument(context.app, NewDocumentRequest("demo"))
            }
        }
        onNodeWithText("문서 만들기").assertIsNotEnabled()
        onNodeWithText("빈 문서").performClick()
        onNodeWithText("문서 만들기").assertIsEnabled()
        onNodeWithText("라이프사이클 선택").assertExists()
    }

    @Test
    fun emptyDefinitionRequiresAState() = runComposeUiTest {
        setContent {
            AgentDocsTheme {
                LibraryPage(16) { LibraryDefinitionEditor(context, LibraryDefinition()) }
            }
        }
        onNodeWithText("정의 저장").assertIsNotEnabled()
        onNodeWithText("첫 상태 추가").performClick()
        onNodeWithText("상태의 의미").assertExists()
        onNodeWithText("상태 제거").assertIsNotEnabled()
    }

    @Test
    fun duplicateCanBeSavedAndRemovalCanBeCancelled() = runComposeUiTest {
        val copy = definition.duplicate()
        setContent { AgentDocsTheme { LibraryPage(16) { LibraryDefinitionEditor(context, copy) } } }
        onNodeWithText("정의 저장").assertIsEnabled()
        onNodeWithText("상태 제거").performClick()
        onNodeWithText("새 시작 상태를 선택하세요").assertIsNotEnabled()
        onNodeWithText("발행").performClick()
        onNodeWithText("완료에서 시작하도록 상태 제거").assertIsEnabled()
        onNodeWithText("취소").performClick()
        onAllNodesWithText("초안").assertCountEquals(2)
        onNodeWithText("정의 저장").assertIsEnabled()
    }

    @Test
    fun templatePreviewKeepsTheTitleAndScope() = runComposeUiTest {
        val draft = LibraryTemplate("", "", 0, false)
        setContent { AgentDocsTheme { TemplateEditor(context, draft, {}, { fail("미리보기에서 저장하면 안 됩니다.") }) } }
        onNodeWithContentDescription("템플릿 이름").performTextInput("새 서평")
        onNodeWithText("현재 스페이스  ▾").performClick()
        onNodeWithText("모든 스페이스").performClick()
        onNodeWithText("본문 미리보기").performClick()
        onNodeWithText("편집으로 돌아가기").performClick()
        onNodeWithContentDescription("템플릿 이름").assertTextEquals("새 서평")
        onNodeWithText("모든 스페이스  ▾").assertExists()
    }

    @Test
    fun boardReturnsToTheSelectedCardAndRespectsPerDocumentPermission() = runComposeUiTest {
        val card = LibraryCard("draft", "원고", "a", 3, false)
        val board = LibraryBoard(definition, listOf(card))
        setContent { AgentDocsTheme { LibraryPage(16) { BoardColumns(context, board, card.id) {} } } }
        onNodeWithText("원고").assertIsFocused()
        onNodeWithText("상태 이동").assertDoesNotExist()
        onNodeWithText("원고").performClick()
        assertEquals(Route.Document("draft"), context.app.route)
        context.app.back()
        assertEquals(Route.Feature("board", "demo", "life:draft"), context.app.route)
    }

    @Test
    fun renderLibraryAtDesktopWidth() {
        for (templates in listOf(true, false)) {
            val scene = ImageComposeScene(1285, 560, Density(1f), Dispatchers.Unconfined) {
                AgentDocsTheme(ThemeMode.DARK) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
                            LibraryPage(if (templates) 36 else 16) {
                                if (templates) {
                                    TemplateHeading(context) {}
                                    TemplateSection(context, true, listOf(sample)) {}
                                    Spacer(Modifier.height(24.dp))
                                    TemplateSection(context, false, listOf(sample.copy(builtIn = false, name = "운영 기록"))) {}
                                } else DefinitionList(context, list)
                            }
                        }
                    }
                }
            }
            try {
                repeat(5) { scene.render(it * 50_000_000L) }
                val png = scene.render().encodeToData(EncodedImageFormat.PNG)
                val name = if (templates) "templates" else "lifecycles"
                val file = File("build/ui-snapshots/library-$name.png")
                file.parentFile.mkdirs()
                file.writeBytes(assertNotNull(png).bytes)
                assertTrue(file.length() > 0)
            } finally {
                scene.close()
            }
        }
    }
}

package xyz.robinjoon.agentdocs.client.ui.features

import agent_docs_client.composeapp.generated.resources.Res
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.*
import kotlinx.serialization.json.*
import kotlin.test.*
import xyz.robinjoon.agentdocs.client.FlowDocument
import xyz.robinjoon.agentdocs.client.editor.flow.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.FakeSessionStore

@OptIn(ExperimentalTestApi::class)
class FlowCanvasUiTest {
    @Test
    fun bundledWireTemplatesRenderAndSelectionCanBeUndone() = runComposeUiTest {
        val templates = runBlocking { Json.parseToJsonElement(Res.readBytes("files/FlowWireTemplates.json").decodeToString()).jsonObject }
        val catalogs = runBlocking { Json.parseToJsonElement(Res.readBytes("files/FlowTokens.json").decodeToString()).jsonObject }
        val initial = newFlow("desktop", "S")
        val scope = FlowScope(initial.last().design.flowId)
        val frame = flowFrames.getValue("desktop")
        var blocks = initial
        flowWires.keys.forEachIndexed { index, kind ->
            blocks = scope.addElement(blocks, kind, templates, frame, index * 45).first
        }
        val doc = FlowDocument("doc", "demo", "path", "편집 예시", "edit", 1, blocks, "draft")
        lateinit var session: FlowSession
        setContent {
            val coroutine = rememberCoroutineScope()
            session = remember { FlowSession(AppState(FakeSessionStore().store, coroutine), doc, templates, coroutine, true, catalogs = catalogs) }
            FlowBody(session)
        }
        waitForIdle()
        onNodeWithText("안내 문구를 입력하세요").assertExists()
        onNodeWithText("항목 2").assertExists()
        runOnIdle {
            val layers = session.scene().root!!.children
            assertEquals(16, layers.size)
            session.selectMany(layers.take(2).map { it.target }.toSet())
        }
        onNodeWithText("요소 2개 선택").assertExists()
        onNodeWithText("묶기").performClick()
        runOnIdle { assertTrue(session.dirty) }
        onNodeWithText("↶ 실행 취소").performClick()
        runOnIdle { assertFalse(session.dirty) }
    }

    @Test
    fun viewFollowsFirstActionAndOpensAnnotationInReadOnlyMode() = runComposeUiTest {
        val first = newFlow("phone", "M")
        val screen = first.last().design.flowId
        val scope = FlowScope(screen)
        val templates = JsonObject(emptyMap())
        val next = first.addScreen(screen)
        val destination = next.last().design.flowId
        val (added, target) = scope.addElement(next, "wa-button", templates, flowFrames.getValue("phone"), 40)
        val blocks = scope.annotate(added, target, "버튼") {
            it.field("description", "저장 조건").field("actions", buildJsonArray {
                addJsonObject {
                    put("mode", "page")
                    put("when", "누르면")
                    putJsonObject("to") { put("screen", destination) }
                }
            })
        }.modifyModel(destination) { it.field("name", "저장 완료") }
        val doc = FlowDocument("doc", "demo", "path", "모의 흐름", "read", 1, blocks, "draft")
        setContent {
            val coroutine = rememberCoroutineScope()
            val session = remember {
                FlowSession(AppState(FakeSessionStore().store, coroutine), doc, templates, coroutine, false)
            }
            FlowBody(session)
        }
        onNodeWithText("편집").assertDoesNotExist()
        onNodeWithText("ⓘ").assertDoesNotExist()
        onNodeWithText("번호 모두 표시").performClick()
        onNodeWithTag("flow-marker-" + target.str("node")).performClick()
        onNodeWithText("저장 조건").assertExists()
        onNodeWithTag("flow-node-" + target.str("node")).performClick()
        onAllNodesWithText("저장 완료").assertCountEquals(2)
        onNodeWithText("← 뒤로").performClick()
        onNodeWithText("저장 조건").assertExists()
    }
}

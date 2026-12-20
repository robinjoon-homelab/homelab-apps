package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.*
import kotlin.test.*
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.flow.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.FakeSessionStore

@OptIn(ExperimentalTestApi::class)
class FlowMaskUiTest {
    private fun node(data: String) = Json.parseToJsonElement(data).jsonObject

    @Test
    fun maskAndBooleanUseTheRenderedBounds() = runComposeUiTest {
        val source = node("""{"id":"circle","kind":"shape","geometry":{"kind":"ellipse"}}""")
        val content = node("""{"id":"red","kind":"box","style":{"fill":"#ff0000"},"children":[]}""")
        val triangle = node("""{"id":"triangle","kind":"vector","viewBox":{"width":100,"height":100},"contours":[{"closed":true,"vertices":[{"x":0,"y":0},{"x":100,"y":0},{"x":0,"y":100}]}]}""")
        val layers = listOf(
            node("""{"kind":"mask","mode":"outline","source":$source,"children":[$content]}"""),
            node("""{"kind":"boolean","operation":"subtract","operands":[$source,$triangle],"style":{"fill":"#ff0000"}}"""),
        )
        val blocks = newFlow("phone", "M")
        val scope = FlowScope(blocks.last().design.flowId)
        val doc = FlowDocument("doc", "demo", "path", "가림", "read", 1, blocks, "draft")
        setContent {
            val coroutine = rememberCoroutineScope()
            val session = remember { FlowSession(AppState(FakeSessionStore().store, coroutine), doc, JsonObject(emptyMap()), coroutine, false) }
            Row {
                layers.forEachIndexed { index, model ->
                    val design = blocks.modifyModel(scope.screen) { it.field("root", model.field("id", "root")) }
                    val layer = FlowScene(design, scope).root!!
                    Box(Modifier.size(100.dp).background(Color.White).testTag("mask-$index")) {
                        FlowRenderer(session, emptyMap(), false, "homelab").Layer(layer, Modifier.fillMaxSize(), root = true)
                    }
                }
            }
        }
        val mask = onNodeWithTag("mask-0").captureToImage().toPixelMap()
        assertEquals(Color.Red, mask[50, 50])
        assertEquals(Color.White, mask[2, 2])
        val difference = onNodeWithTag("mask-1").captureToImage().toPixelMap()
        assertEquals(Color.White, difference[30, 30])
        assertEquals(Color.Red, difference[70, 70])
    }

    @Test
    fun stateFeedbackKeepsDraftAndVisibleTargetsSeparate() = runComposeUiTest {
        val initial = newFlow("phone", "M")
        val base = FlowScope(initial.last().design.flowId)
        val (added, target) = base.addElement(initial, "wa-button", JsonObject(emptyMap()), flowFrames.getValue("phone"), 20)
        val states = added.addState(base.screen, "변경")
        val state = base.copy(state = states.last().design.flowId)
        val blocks = state.editNode(states, target, "visible", JsonPrimitive(false))
        val doc = FlowDocument("doc", "demo", "path", "상태", "comment", 1, blocks, "draft")
        lateinit var session: FlowSession
        setContent {
            val coroutine = rememberCoroutineScope()
            session = remember { FlowSession(AppState(FakeSessionStore().store, coroutine), doc, JsonObject(emptyMap()), coroutine, false) }
            FlowBody(session)
        }
        runOnIdle {
            assertEquals(setOf(target), session.activeAnnotations.keys)
            session.draft = "기본 초안"
            session.go(FlowFocus(state))
            assertTrue(session.activeAnnotations.isEmpty())
            assertEquals("", session.draft)
            session.draft = "별도 초안"
            session.travel(true)
            assertEquals("기본 초안", session.draft)
            session.travel(false)
            assertEquals("별도 초안", session.draft)
        }
    }
}

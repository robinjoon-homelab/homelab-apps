package xyz.robinjoon.agentdocs.client

import java.io.File
import java.util.UUID
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import xyz.robinjoon.agentdocs.client.editor.flow.*

class FlowLoopbackTest {
    @Test
    fun createEditSaveReadAndProtectStaleVersion() {
        val jar = System.getenv("AGENT_DOCS_TEST_JAR")
        assumeTrue("테스트용 서버 JAR을 지정하지 않았습니다.", !jar.isNullOrBlank())
        LoopbackServer(File(requireNotNull(jar))).use { server ->
            server.start()
            val store = Store(server.clientDirectory, vault = MemorySessionVault(), testOrigin = server.origin)
            try {
                runBlocking {
                    val login = store.startLogin(server.origin, "http://127.0.0.1:52401/oauth/callback")
                    store.completeLogin(login, server.callback(login, "fixture"))
                    store.createSpace("모의 공간", "demo", "")
                    val doc = store.createFlow("demo", "모의 흐름", "demo", newFlow("desktop", "M"), UUID.randomUUID().toString())
                    val base = doc.blocks.models("screen").single().design.flowId
                    val next = doc.blocks.addScreen(base)
                    val destination = next.models("screen").last().design.flowId
                    val scope = FlowScope(base)
                    val (added, target) = scope.addElement(next, "wa-button", JsonObject(emptyMap()), flowFrames.getValue("desktop"), 24)
                    val annotated = scope.annotate(added, target, "완료") {
                        it.field("description", "저장하고 이동").field("actions", buildJsonArray {
                            addJsonObject {
                                put("when", "확인")
                                put("mode", "page")
                                putJsonObject("to") { put("screen", destination) }
                            }
                        })
                    }
                    val states = annotated.addState(base, "완료")
                    val state = FlowScope(base, states.models("state").single().design.flowId)
                    val edited = state.editNode(states, target, "library.text", JsonPrimitive("저장됨"))
                    val templates = Json.parseToJsonElement(
                        File("../composeApp/src/commonMain/composeResources/files/FlowWireTemplates.json").readText(),
                    ).jsonObject
                    val withParts = (flowWires.keys + flowParts.keys + flowShapes.keys).foldIndexed(edited) { index, data, key ->
                        FlowScope(destination).addElement(data, key, templates, flowFrames.getValue("desktop"), index * 22).first
                    }
                    val saved = store.saveFlow(doc, withParts)
                    val reopened = store.openFlow(doc.id)
                    assertEquals(saved.version, reopened.version)
                    assertEquals(saved.blocks, reopened.blocks)
                    assertEquals("저장됨", FlowScene(reopened.blocks, state).root!!.children.single().node.obj("library").str("text"))
                    assertEquals(33, FlowScene(reopened.blocks, FlowScope(destination)).root!!.children.size)
                    val annotation = state.annotations(reopened.blocks).getValue(target)
                    assertEquals("저장하고 이동", annotation.design.str("description"))
                    store.flowComment(reopened, annotation.flowId, reopened.blocks.models("state").single().flowId, "확인")
                    assertEquals(annotation.flowId, store.flowThreads(reopened).single().thread.blockId)
                    assertFailsWith<ClientConflict> { store.saveFlow(doc, edited) }
                    store.logout()
                }
            } finally {
                store.close()
            }
        }
    }
}

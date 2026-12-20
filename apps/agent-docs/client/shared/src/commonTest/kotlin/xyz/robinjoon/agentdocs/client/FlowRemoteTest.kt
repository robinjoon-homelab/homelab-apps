package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

class FlowRemoteTest {
    @Test
    fun opensStoredScreenAndStateWithEncodedModelAddress() {
        val initial = newFlow("phone", "M")
        val scope = FlowScope(initial.last().design.flowId)
        val (base, target) = scope.addElement(initial, "wa-button", JsonObject(emptyMap()), flowFrames.getValue("phone"), 22)
        val state = base.addState(scope.screen, "저장")
        val blocks = state.map { it.field("id", "stored-" + it.flowId) }
        val query = flowQuery(blocks[1].flowId, blocks.last().flowId, target)
        assertEquals(FlowLocation(scope.copy(state = state.last().design.flowId), target), blocks.flowLocation(query))
        assertNull(blocks.flowLocation(query + "&flowScreen=bad"))
        assertNull(blocks.flowLocation("?flowScreen=" + scope.screen))
        assertNull(blocks.flowLocation(query + "&flowVia=bad"))
    }

    @Test
    fun handlesVersionsPermissionsAndUntouchedFields() = runTest {
        val initial = newFlow("desktop", "Q")
        val blocks = initial.modifyModel(initial.last().design.flowId) { it.field("future", JsonPrimitive(77)) }
        val stored = JsonArray(blocks.map { it.field("hash", "server") })
        val document = """{"id":"doc","space":{"slug":"team"},"title":"모의 흐름","path":"flow","version":5,"permission":"edit","type":"flow","blocks":$stored}"""
        var saved = false
        val engine = MockEngine { request ->
            suspend fun payload() = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
            when (request.url.encodedPath) {
                "/api/me" -> respond("""{"login":"reader","owner":false}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
                "/api/spaces/team/documents" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals("flow", payload().str("type"))
                    assertEquals("Q", payload().str("idPrefix"))
                    assertEquals(JsonArray(blocks), payload()["blocks"])
                    respond(document)
                }
                "/api/documents/doc" -> respond(document)
                "/api/documents/doc/content" -> {
                    assertEquals(HttpMethod.Put, request.method)
                    assertEquals("5", payload().str("baseVersion"))
                    assertEquals(JsonArray(blocks), payload()["blocks"])
                    if (saved) respond("{}", HttpStatusCode.Conflict) else {
                        saved = true
                        respond("""{"version":6,"revision":3,"blocks":$stored}""")
                    }
                }
                "/api/documents/doc/threads" -> {
                    assertEquals("storage", payload().obj("anchor").str("blockId"))
                    assertEquals("state", payload().obj("anchor").str("viewedStateId"))
                    respond("{}")
                }
                "/api/documents/doc/flow-design/preview" -> respond("""{"version":7,"blocks":$stored}""")
                else -> fail("예상하지 않은 경로입니다.")
            }
        }
        val store = Store("unused", HttpClient(engine), MemorySessionVault(SavedSession("https://docs.example", "test").encode()))
        try {
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
            val doc = store.createFlow("team", "모의 흐름", "flow", blocks, "op")
            assertEquals(doc, store.openFlow("doc"))
            assertEquals(blocks, doc.blocks)
            assertFailsWith<IllegalArgumentException> { store.saveFlow(doc.copy(permission = "comment"), blocks) }
            assertFailsWith<IllegalArgumentException> { store.flowComment(doc.copy(permission = "read"), "storage", null, "의견") }
            store.flowComment(doc.copy(permission = "comment"), "storage", "state", "의견")
            assertEquals(6L, store.saveFlow(doc, blocks).version)
            assertFailsWith<ClientConflict> { store.saveFlow(doc, blocks) }
            assertFailsWith<ClientConflict> { store.previewFlow(doc) }
            assertFailsWith<IllegalArgumentException> { store.openFlow("../doc") }
        } finally {
            store.close()
        }
    }
}

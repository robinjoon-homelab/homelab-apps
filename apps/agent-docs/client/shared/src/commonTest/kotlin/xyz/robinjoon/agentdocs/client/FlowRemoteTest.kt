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

    private fun JsonObject.reply() = field("space", buildJsonObject { put("slug", "team") }).field("id", "doc")
        .field("version", JsonPrimitive(1)).field("permission", "edit").toString()

    private suspend fun signedIn(answer: suspend (String, JsonObject) -> String): Store {
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/api/me") {
                respond("""{"login":"writer","owner":false}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
            } else {
                val body = request.body.toByteArray().decodeToString().ifEmpty { "{}" }
                val reply = answer("${request.method.value} ${request.url.encodedPath}", Json.parseToJsonElement(body).jsonObject)
                if (reply.isEmpty()) respond("", HttpStatusCode.Conflict) else respond(reply)
            }
        }
        return Store("unused", HttpClient(engine), MemorySessionVault(SavedSession("https://docs.example", "test").encode()))
            .also { assertEquals(SessionRestore.RESTORED, it.restoreSession()) }
    }

    @Test
    fun createsOnlyFlowsWithANormalizedPathAndNoParents() = runTest {
        val sent = mutableListOf<JsonObject>()
        val store = signedIn { path, body ->
            assertEquals("POST /api/spaces/team/documents", path)
            sent += body
            body.reply()
        }
        try {
            val blocks = newFlow("desktop", "M")
            assertEquals("doc", store.createFlow("team", " 새 화면 ", " / guides /day", blocks, "op").id)
            val body = sent.single()
            assertEquals(setOf("type", "path", "title", "frame", "idPrefix", "opId", "blocks"), body.keys)
            assertEquals(listOf("flow", "guides/day", "새 화면", "desktop", "M", "op"),
                listOf("type", "path", "title", "frame", "idPrefix", "opId").map { body.str(it) })
            assertEquals("M-01", body.rows("blocks").last().design.str("code"))
            for (path in listOf("", " / ", "invalid path", "a/" + "x".repeat(81), (1..11).joinToString("/") { "s$it" })) {
                assertFailsWith<IllegalArgumentException> { store.createFlow("team", "제목", path, blocks, "op") }
            }
            for (path in listOf("guides/", "guides/day / ")) {
                val refused = assertFailsWith<IllegalArgumentException> { store.createFlow("team", "제목", path, blocks, "op") }
                assertEquals("경로 끝에 문서 이름을 넣으세요. 예: guides/setup", refused.message)
            }
            assertFailsWith<IllegalArgumentException> { store.createFlow("team", " ", "good", blocks, "op") }
            assertEquals(1, sent.size, "잘못된 입력은 보내지 않는다")
        } finally {
            store.close()
        }
    }

    @Test
    fun movingSendsOnlyTheNewPathAndOrdinaryDocumentsDoNotOpen() = runTest {
        val blocks = JsonArray(newFlow("phone", "M"))
        fun document(path: String, type: String = "flow", version: Int = 4) =
            """{"id":"doc","type":"$type","space":{"slug":"team"},"path":"$path","title":"흐름","version":$version,"revision":2,
            "permission":"edit","status":"confirmed","tags":["샘플"],"assignee":"writer","blocks":$blocks}"""
        val store = signedIn { path, body ->
            when (path) {
                "GET /api/documents/doc" -> document("old")
                "GET /api/documents/plain" -> document("plain", type = "doc")
                "PATCH /api/documents/doc" -> {
                    assertEquals("""{"baseVersion":4,"path":"guides/old"}""", body.toString())
                    document("guides/old", version = 5)
                }
                else -> fail(path)
            }
        }
        try {
            val current = store.openFlow("doc")
            val header = current.header
            val moved = store.updateFlowHeader(current, header.copy(summary = header.summary.copy(path = "guides/old")))
            assertEquals("guides/old", moved.path)
            assertEquals(5L, moved.version)
            assertEquals("writer", moved.assignee)
            assertFailsWith<IllegalArgumentException> { store.updateFlowHeader(current.copy(permission = "comment"), header) }
            assertFailsWith<IllegalArgumentException> { store.openFlow("plain") }
        } finally {
            store.close()
        }
    }
}

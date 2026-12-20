package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class HistoryRemoteTest {
    private val origin = "https://docs.example"
    private val from = "2026-01-02T15:00:00Z"
    private val to = "2026-01-03T14:59:59.999Z"

    private suspend fun store(): Store {
        val engine = MockEngine { request ->
            val parameters = request.url.parameters
            when (request.url.encodedPath) {
                "/api/me" -> respond("""{"login":"viewer","owner":false}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
                "/api/documents/doc/revisions" -> {
                    assertEquals("agent", parameters["actor"])
                    assertEquals(from, parameters["from"])
                    assertEquals(to, parameters["to"])
                    respond("""[{"revision":2,"actor":{"kind":"agent","login":"author","agent":{"clientName":"Codex (chatgpt.com)"}},"createdAt":"$from","source":"mcp","summary":"정리","threadIds":["thread"],"name":"초안","importProvenance":{"tool":"Markdown","originalPath":"a.md"}}]""")
                }
                "/api/documents/doc/diff" -> {
                    assertEquals("2", parameters["from"])
                    assertEquals("3", parameters["to"])
                    respond("""{"from":2,"to":3,"unified":"+diff","changes":[{"blockId":"block","change":"modified","changedCells":[{"rowId":"r","columnId":"c"}]}]}""")
                }
                "/api/documents/doc/revisions/2/name" -> {
                    val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
                    assertEquals(HttpMethod.Post, request.method)
                    if (body["name"] == JsonPrimitive("")) respond("""{"name":null}""")
                    else respond("", HttpStatusCode.Forbidden)
                }
                "/api/documents/doc/restore", "/api/documents/doc/restore-block" -> {
                    val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
                    assertEquals(2, body.getValue("revision").jsonPrimitive.int)
                    assertEquals(9, body.getValue("baseVersion").jsonPrimitive.int)
                    if (request.url.encodedPath.endsWith("-block")) assertEquals("block", body["blockId"]?.jsonPrimitive?.content)
                    respond("", HttpStatusCode.Conflict)
                }
                else -> throw AssertionError("예상하지 않은 경로입니다.")
            }
        }
        return Store("unused", HttpClient(engine), MemorySessionVault(SavedSession(origin, "session").encode())).also {
            assertEquals(SessionRestore.RESTORED, it.restoreSession())
        }
    }

    @Test
    fun keepsDelegatingLoginSeparateFromAgentAndReadsTableDiff() = runTest {
        val store = store()
        try {
            val revision = store.revisions("doc", "agent", from, to).single()
            assertEquals("author", revision.actorLogin)
            assertEquals("Codex (chatgpt.com)", revision.author)
            assertEquals("a.md", revision.originalPath)
            assertEquals(listOf("thread"), revision.threadIds)
            val diff = store.diff("doc", 2, 3)
            assertEquals("+diff", diff.unified)
            assertEquals(listOf(ClientCellRef("r", "c")), diff.changes.single().changedCells)
        } finally { store.close() }
    }

    @Test
    fun sendsEmptyNameAndRespectsPermissionAndVersionFailures() = runTest {
        val store = store()
        try {
            assertNull(store.nameRevision("doc", 2, ""))
            assertFailsWith<IllegalStateException> { store.nameRevision("doc", 2, "이름") }
            val doc = ClientDocument(ClientSummary("doc", "space", "path", "문서"), 9, 3, "edit", emptyList())
            assertFailsWith<ClientConflict> { store.restore(doc, 2) }
            assertFailsWith<ClientConflict> { store.restoreBlock(doc, 2, "block") }
        } finally { store.close() }
    }
}

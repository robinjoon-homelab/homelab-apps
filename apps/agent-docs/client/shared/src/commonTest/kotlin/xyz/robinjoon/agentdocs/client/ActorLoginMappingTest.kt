package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

/** Comment authors and block changes keep the real login next to the shown name, agents' delegating login too. */
class ActorLoginMappingTest {
    private val origin = "https://docs.example"
    private val human = """{"kind":"human","login":"person","agent":null}"""
    private val agent = """{"kind":"agent","login":"person","agent":{"connectionId":"c","clientName":"Claude Code (claude.ai)"}}"""

    private suspend fun store(): Store {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/me" -> respond("""{"login":"viewer","owner":false}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
                "/api/documents/doc" -> respond(
                    """{"id":"doc","spaceSlug":"space","path":"p","title":"문서","version":1,"revision":2,"permission":"edit",
                    "blocks":[],"status":"draft","tags":[],"assignee":null,
                    "blockChanges":[{"blockId":"b1","actor":$agent,"revision":2,"at":"2026-01-01T00:00:00Z"},
                    {"blockId":"b2","actor":$human,"revision":1,"at":"2026-01-01T00:00:00Z"},
                    {"blockId":"b3","actor":{"kind":"human"},"revision":1,"at":"2026-01-01T00:00:00Z"}]}""",
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                "/api/documents/doc/threads" -> respond(
                    """[{"id":"t","documentId":"doc","status":"open","own":true,"anchor":{"kind":"document"},
                    "comments":[{"id":"c1","author":$human,"body":"첫","createdAt":"2026-01-01T00:00:00Z","own":true},
                    {"id":"c2","author":$agent,"body":"둘","createdAt":"2026-01-01T00:00:00Z","own":false}]}]""",
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                else -> throw AssertionError("예상하지 않은 경로입니다: ${request.url.encodedPath}")
            }
        }
        return Store("unused", HttpClient(engine), MemorySessionVault(SavedSession(origin, "session").encode())).also {
            assertEquals(SessionRestore.RESTORED, it.restoreSession())
        }
    }

    @Test
    fun commentsKeepTheAuthorsLoginBesideTheAgentName() = runTest {
        val store = store()
        try {
            val (person, claude) = store.threads("doc").single().comments
            assertEquals("person" to "person", person.author to person.authorLogin)
            assertFalse(person.agent)
            assertEquals("Claude Code (claude.ai)" to "person", claude.author to claude.authorLogin)
            assertTrue(claude.agent)
        } finally { store.close() }
    }

    @Test
    fun blockChangesKeepTheActorsLoginAndAMissingOneIsEmpty() = runTest {
        val store = store()
        try {
            val changes = store.open("doc").blockChanges
            assertEquals(listOf("person", "person", ""), changes.map { it.actorLogin })
            assertEquals(listOf("Claude Code (claude.ai)", "person", ""), changes.map { it.actor })
        } finally { store.close() }
    }
}

package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.headersOf
import kotlin.test.*
import kotlinx.coroutines.test.runTest

class SpaceOverviewTest {
    @Test
    fun sortsByLastActivityOrCreationAndKeepsArchivedSpaces() = runTest {
        val source = """[
            {"slug":"old","name":"Old","lastActivityAt":"2025-01-01","createdAt":"2025-01-03"},
            {"slug":"new","name":"New","lastActivityAt":null,"createdAt":"2025-01-02"},
            {"slug":"past","name":"Past","lastActivityAt":"2025-01-04","archivedAt":"2025-01-05"}
        ]"""
        val list = store(source, "/api/spaces").homeByActivity()
        assertEquals(listOf("past", "new", "old"), list.map { it.slug })
        assertTrue(list.first().archived)
    }

    @Test
    fun explicitReadWinsOverOwnerAndLocalPathsNeverOpenAsUrls() = runTest {
        val detail = store("""{"slug":"new","name":"New","permission":"read","links":[
            {"kind":"github_repository","value":"sample/docs"},{"kind":"local_path","value":"/tmp/demo"},
            {"kind":"url","value":"javascript:foo"}
        ]}""", "/api/spaces/old").spaceOverview("old")
        assertEquals("new", detail.space.slug)
        assertFalse(detail.space.canEdit)
        assertEquals(listOf("https://github.com/sample/docs", null, null), detail.links.map { it.href })
        val legacy = store("""{"slug":"old","name":"Old"}""", "/api/spaces/old").spaceOverview("old")
        assertTrue(legacy.space.canEdit)
    }

    private suspend fun store(body: String, path: String): ClientStore {
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/api/me") {
                respond("""{"login":"sample","owner":true}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
            } else {
                check(request.url.encodedPath == path)
                respond(body)
            }
        }
        val vault = MemorySessionVault(SavedSession("https://docs.example", "test").encode())
        return Store("unused", HttpClient(engine), vault).also { assertEquals(SessionRestore.RESTORED, it.restoreSession()) }
    }
}

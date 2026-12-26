package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import xyz.robinjoon.agentdocs.client.editor.flow.newFlow

class MediaAssetsTest {
    @Test
    fun usesSpaceForUploadsAndDocumentForReads() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/me" -> respond("""{"login":"reader","owner":false}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
                "/api/spaces/team/assets" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    val multipart = request.body.toByteArray().decodeToString()
                    assertContains(multipart, "sample.png")
                    assertContains(multipart, "picture-bytes")
                    respond("""{"id":"a","fileName":"sample.png","mediaType":"image/png","size":13}""")
                }
                "/api/documents/doc/assets/b/content" -> respond(byteArrayOf(0, -1))
                "/api/documents/doc/assets/removed/content" -> respond("", HttpStatusCode.Forbidden)
                else -> fail("예상하지 않은 경로입니다.")
            }
        }
        val store = Store("unused", HttpClient(engine), MemorySessionVault(SavedSession("https://docs.example", "test").encode()))
        try {
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
            val doc = FlowDocument("doc", "team", "path", "title", "edit", 1, newFlow("phone", "M"), "draft")
            val picture = "picture-bytes".encodeToByteArray()
            assertEquals("a", store.flowImage(doc, "sample.png", "image/png", picture))
            assertContentEquals(byteArrayOf(0, -1), store.mediaBytes(doc.id, "b"))
            assertFails { store.mediaBytes(doc.id, "removed") }
            assertFailsWith<IllegalArgumentException> { store.mediaBytes(doc.id, "../a") }
            assertFailsWith<IllegalArgumentException> { store.flowImage(doc.copy(permission = "comment"), "a.png", "image/png", picture) }
            assertFailsWith<IllegalArgumentException> { store.flowImage(doc, "a.png", "image/png", byteArrayOf()) }
            assertFailsWith<IllegalArgumentException> { store.flowImage(doc, "a.txt", "text/plain", picture) }
        } finally {
            store.close()
        }
    }
}

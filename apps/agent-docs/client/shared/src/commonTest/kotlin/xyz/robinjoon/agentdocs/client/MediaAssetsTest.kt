package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class MediaAssetsTest {
    @Test
    fun usesSpaceForUploadsAndDocumentForReads() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/me" -> respond("""{"login":"reader","owner":false}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
                "/api/spaces/team/assets" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    val multipart = request.body.toByteArray().decodeToString()
                    assertContains(multipart, "sample.html")
                    assertContains(multipart, "<p>mockup</p>")
                    respond("""{"id":"a","fileName":"sample.html","mediaType":"text/html","size":13}""")
                }
                "/api/assets/a/source" -> respond("""{"source":"<p>template</p>"}""")
                "/api/assets/scene/content" -> respond("""{"type":"excalidraw"}""")
                "/api/documents/doc/assets/a/source" -> respond("""{"source":"<p>mockup</p>"}""")
                "/api/documents/doc/assets/b/content" -> respond(byteArrayOf(0, -1))
                "/api/documents/doc/assets/removed/content" -> respond("", HttpStatusCode.Forbidden)
                else -> fail("예상하지 않은 경로입니다.")
            }
        }
        val store = Store("unused", HttpClient(engine), MemorySessionVault(SavedSession("https://docs.example", "test").encode()))
        try {
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
            val doc = ClientDocument(ClientSummary("doc", "team", "path", "title"), 1, 1, "edit", emptyList())
            val html = "<p>mockup</p>"
            val asset = store.attachMedia(doc, "sample.html", "text/html", html.encodeToByteArray())
            assertEquals(MediaAsset("a", "sample.html", "text/html"), asset)
            assertEquals("<p>template</p>", store.mediaSource(null, asset.id))
            assertEquals("""{"type":"excalidraw"}""", store.mediaBytes(null, "scene").decodeToString())
            assertEquals(html, store.mediaSource(doc.id, asset.id))
            assertContentEquals(byteArrayOf(0, -1), store.mediaBytes(doc.id, "b"))
            assertFails { store.mediaBytes(doc.id, "removed") }
            assertFailsWith<IllegalArgumentException> { store.mediaBytes(doc.id, "../a") }
            assertFailsWith<IllegalArgumentException> { store.attachMedia(doc.copy(permission = "comment"), "a", "text/plain", byteArrayOf(1)) }
            assertFailsWith<IllegalArgumentException> { store.attachMedia(doc, "a", "text/plain", byteArrayOf()) }
        } finally {
            store.close()
        }
    }
}

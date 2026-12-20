package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemoteOperationTest {
    private val origin = "https://docs.example"
    private val vault = MemorySessionVault(SavedSession(origin, "test").encode())
    private val me = """{"login":"reader","owner":false}"""
    private val cookies = headersOf("Set-Cookie", "XSRF-TOKEN=fresh")

    private fun store(engine: MockEngine) = Store("unused", HttpClient(engine) { followRedirects = false }, vault)

    @Test
    fun sessionScopeAndArbitraryJson() = runTest {
        val store = store(MockEngine { request ->
            check(request.url.host == "docs.example")
            if (request.url.encodedPath == "/api/me") {
                respond(me, headers = cookies)
            } else {
                check(request.headers["X-XSRF-TOKEN"] == "fresh")
                check(request.headers[HttpHeaders.Cookie].orEmpty().contains("agent_docs_session=test"))
                check(request.body.toByteArray().decodeToString() == "[1]")
                respond("", HttpStatusCode.NoContent)
            }
        })
        try {
            assertFails { store.withRemote { requestJson("/api/list") } }
            store.restoreSession()
            assertFails { store.withRemote { requestJson("https://outside.example") } }
            assertFails { store.withRemote { requestJson("//outside.example") } }
            val result = store.withRemote { requestJson("/api/list", HttpMethod.Post, JsonArray(listOf(JsonPrimitive(1)))) }
            assertEquals(JsonNull, result)
            vault.saved = null
            assertFailsWith<SessionChanged> { store.withRemote { requestJson("/api/list") } }
            assertNull(store.login)
        } finally {
            store.close()
        }
    }

    @Test
    fun statusAndMultipartFieldsArePreserved() = runTest {
        val store = store(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/me" -> respond(me, headers = cookies)
                "/api/assets" -> {
                    check(request.headers["X-XSRF-TOKEN"] == "fresh")
                    val raw = request.body.toByteArray().decodeToString()
                    check("source.md" in raw && "text/markdown" in raw && "내용" in raw && "sample" in raw)
                    respond("""{"id":"asset"}""")
                }
                "/api/conflict" -> respond("""{"membershipId":"member"}""", HttpStatusCode.Conflict)
                "/api/data" -> respond("""{"code":"export_incomplete","scanComplete":false}""", HttpStatusCode.InternalServerError)
                else -> respond("", HttpStatusCode.Forbidden)
            }
        })
        try {
            store.restoreSession()
            val asset = store.withRemote {
                upload("/api/assets", "source.md", "text/markdown", "내용".encodeToByteArray(), mapOf("name" to "sample"))
            }
            assertEquals("asset", asset.required("id"))
            val conflict = assertFailsWith<ClientConflict> { store.withRemote { requestJson("/api/conflict") } }
            assertEquals("member", conflict.membershipId)
            assertFailsWith<ExportIncomplete> { store.withRemote { download("/api/data") } }
            assertFails { store.withRemote { download("/api/hidden") } }
            assertEquals("reader", store.login)
        } finally {
            store.close()
        }
    }

    @Test
    fun eventsStopAfterRevocationAndOnlyExpiredLoginClearsCredentials() = runTest {
        for (reason in listOf("not_found", "unauthenticated")) {
            val store = store(MockEngine { request ->
                if (request.url.encodedPath == "/api/me") respond(me, headers = cookies)
                else {
                    check(request.headers[HttpHeaders.Accept] == "text/event-stream")
                    respond(
                        ":heartbeat\n\nevent:permission\ndata:{\"permission\":\"comment\"}\n\n" +
                            "event:invalidate\ndata:{}\n\nevent:revoked\ndata:{\"reason\":\"$reason\"}\n\n",
                        headers = headersOf("Content-Type", "text/event-stream"),
                    )
                }
            })
            try {
                store.restoreSession()
                val events = store.documentEvents("document").toList()
                assertEquals(listOf("permission", "invalidate", "revoked"), events.map { it.type })
                assertEquals("comment", events.first().permission)
                assertEquals(reason, events.last().reason)
                assertTrue((vault.saved == null) == (reason == "unauthenticated"))
            } finally {
                store.close()
            }
        }
    }
}

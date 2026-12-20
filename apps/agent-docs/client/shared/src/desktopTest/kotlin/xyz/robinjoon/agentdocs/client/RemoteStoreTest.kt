package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okio.ByteString.Companion.encodeUtf8
import xyz.robinjoon.agentdocs.client.editor.EditorBlock
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemoteStoreTest {
    @Test
    fun userSessionAndSaveDoNotLeakIntoLocalWorkspace() = runTest {
        var challenge = ""
        val engine = MockEngine { request ->
            assertEquals("docs.example", request.url.host)
            assertNull(request.headers[HttpHeaders.Authorization])
            if (request.method != HttpMethod.Get) {
                assertEquals("example", request.headers["X-XSRF-TOKEN"])
                assertTrue("XSRF-TOKEN=example" in request.headers[HttpHeaders.Cookie].orEmpty())
            }
            when (request.url.encodedPath) {
                "/api/app-login/csrf" -> respond("", headers = headersOf("Set-Cookie", "XSRF-TOKEN=example; Path=/"))
                "/api/app-login/start" -> {
                    val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
                    check(body.required("method") == "S256" && "verifier" !in body)
                    challenge = body.required("challenge")
                    respond(TICKET)
                }
                "/api/app-login/exchange" -> {
                    val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
                    val digest = body.required("verifier").encodeUtf8().sha256().base64Url().trimEnd('=')
                    check(challenge == digest && body.required("redirectUri") == CALLBACK)
                    respond("", HttpStatusCode.NoContent, headersOf("Set-Cookie", "agent_docs_session=person; HttpOnly; Secure"))
                }
                "/api/me" -> {
                    assertTrue("agent_docs_session=person" in request.headers[HttpHeaders.Cookie].orEmpty())
                    respond("""{"login":"sample","agent":null,"owner":false}""")
                }
                "/api/spaces/demo/documents" -> {
                    if (request.url.parameters["cursor"] == "next") respond("[]")
                    else respond("[$DOC]", headers = headersOf("X-Next-Cursor", "next"))
                }
                "/api/documents/doc" -> respond(DOC)
                "/api/documents/doc/content" -> {
                    val payload = request.body.toByteArray().decodeToString()
                    assertEquals(HttpMethod.Put, request.method)
                    assertEquals("""{"baseVersion":3,"blocks":[$BLOCK]}""", payload)
                    respond("""{"version":4,"revision":2,"blocks":[$BLOCK]}""")
                }
                "/api/documents/doc/trash" -> respond("""{"code":"conflict"}""", HttpStatusCode.Conflict)
                "/api/documents/doc/untrash" -> respond("""{"code":"taken"}""", HttpStatusCode.Conflict)
                "/logout" -> respond("", HttpStatusCode.Found)
                else -> error("unexpected path")
            }
        }
        val directory = Files.createTempDirectory("native-http").toFile()
        val store = Store(directory.absolutePath, HttpClient(engine) { followRedirects = false }, MemorySessionVault())
        try {
            val login = store.startLogin("https://docs.example", CALLBACK)
            check(login.authorizationUrl.startsWith("https://docs.example/oauth2/authorization/github?"))
            store.completeLogin(login, "$CALLBACK?code=$CODE&state=${login.state}")
            assertEquals("sample", store.login)
            assertFalse(store.owner)
            val doc = store.open(store.documents("demo").single().id)
            val block = EditorBlock("sample0001", "paragraph", BLOCK)
            val saved = store.save(doc.copy(blocks = listOf(block)))
            assertEquals(4L, saved.version)
            assertEquals(block, saved.blocks.single())
            assertFailsWith<ClientConflict> { store.save(saved) }
            assertFailsWith<ClientConflict> { store.trash(doc.id) }
            assertFailsWith<IllegalStateException> { store.untrash(doc.id) }
            store.logout()
            assertNull(store.login)
            assertTrue(directory.listFiles().orEmpty().isEmpty())
            assertEquals("local", store.home().single().slug)
        } finally {
            store.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun rejectsUntrustedOriginsAndAgentPrincipals() = runTest {
        val client = HttpClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/app-login/csrf" -> respond("", headers = headersOf("Set-Cookie", "XSRF-TOKEN=token"))
                "/api/app-login/start" -> respond(TICKET)
                "/api/app-login/exchange" -> respond("", HttpStatusCode.NoContent, headersOf("Set-Cookie", "agent_docs_session=person"))
                "/api/me" -> respond("""{"login":"sample","agent":"agent","owner":false}""")
                else -> error("unexpected path")
            }
        })
        val store = Store("unused", client, MemorySessionVault())
        try {
            assertFails { store.startLogin("http://docs.example", CALLBACK) }
            assertFails { store.startLogin("https://docs.example@untrusted.example", CALLBACK) }
            assertFails { store.startLogin("https://untrusted.example", CALLBACK) }
            val login = store.startLogin("https://docs.example", CALLBACK)
            assertFails { store.completeLogin(login, "$CALLBACK?code=$CODE&state=${login.state}") }
            assertNull(store.login)
        } finally {
            store.close()
        }
    }

    @Test
    fun rejectsCancelledMixedReplayedAndMalformedCallbacks() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/app-login/csrf" -> respond("", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
                "/api/app-login/start" -> respond(TICKET)
                else -> throw AssertionError("검증되지 않은 콜백을 전송했습니다.")
            }
        }
        val store = Store("unused", HttpClient(engine), MemorySessionVault())
        try {
            suspend fun start() = store.startLogin("https://docs.example", CALLBACK)
            val old = start()
            val current = start()
            assertFails { store.completeLogin(old, "$CALLBACK?state=${old.state}&code=$CODE") }
            store.cancelLogin(old)
            val denied = assertFails { store.completeLogin(current, "$CALLBACK?state=${current.state}&error=not_allowed") }
            assertTrue(denied.message.orEmpty().contains("스페이스 초대"))
            val cancelled = start()
            store.cancelLogin(cancelled)
            assertFails { store.completeLogin(cancelled, "$CALLBACK?state=${cancelled.state}&code=$CODE") }
            for (invalid in listOf("http://127.0.0.1:0/oauth/callback", "$CALLBACK/", "http://localhost:52345/oauth/callback")) {
                assertFails { store.startLogin("https://docs.example", invalid) }
            }
            for (suffix in listOf("&state=bad", "&error=failed", "#fragment", "&code=$CODE")) {
                val login = start()
                val uri = "$CALLBACK?code=$CODE&state=${login.state}"
                assertFails { store.completeLogin(login, uri + suffix) }
                assertFails { store.completeLogin(login, uri) }
            }
            val mixed = start()
            assertFails { store.completeLogin(mixed, "$CALLBACK?code=$CODE&state=${old.state}") }
            val wrong = start()
            assertFails { store.completeLogin(wrong, "http://127.0.0.1:1234/oauth/callback?code=$CODE&state=${wrong.state}") }
            assertNull(store.login)
        } finally {
            store.close()
        }
    }

    @Test
    fun remoteRetriesNeverWriteLocalDataUntilExplicitLogout() = runTest {
        for (changed in listOf(false, true)) {
            val directory = Files.createTempDirectory("session-retry").toFile()
            val vault = MemorySessionVault(SavedSession("https://docs.example", "first").encode())
            val engine = MockEngine { request ->
                if (request.url.encodedPath == "/api/me") {
                    respond("""{"login":"sample","owner":false}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=fresh"))
                } else {
                    respond("", HttpStatusCode.Unauthorized)
                }
            }
            val store = Store(directory.absolutePath, HttpClient(engine) { followRedirects = false }, vault)
            try {
                val local = store.create("local", "테스트", "기존 제목")
                assertEquals(SessionRestore.RESTORED, store.restoreSession())
                val newer = SavedSession("https://other.example", "second").encode()
                if (changed) vault.saved = newer
                assertFails { store.home() }
                assertNull(store.login)
                assertFails { store.save(local.copy(summary = local.summary.copy(title = "잘못된 제목"))) }
                assertFails { store.create("local", "재시도", "재시도") }
                assertFails { store.trash(local.id) }
                assertFails { store.documents("local") }
                store.logout()
                assertEquals("기존 제목", store.open(local.id).title)
                assertTrue(store.documents("local").none { it.path == "재시도" })
                assertTrue(vault.saved == if (changed) newer else null)
            } finally {
                store.close()
                directory.deleteRecursively()
            }
        }
    }

    private companion object {
        const val CALLBACK = "xyz.robinjoon.agentdocs.client://oauth/callback"
        const val CODE = "0123456789012345678901234567890123456789012"
        const val TICKET = """{"issuer":"https://docs.example","requestId":"$CODE"}"""
        const val DOC = """{"id":"doc","path":"path","title":"title","type":"doc","permission":"edit","status":"draft","version":3,"revision":1,"blocks":[],"tags":[],"space":{"slug":"demo"}}"""
        const val BLOCK = """{"id":"sample0001","type":"paragraph","text":"텍스트","unknown":true}"""
    }
}

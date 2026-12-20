package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivityAvatarTest {
    private val actor = """{"kind":"agent","login":"person","agent":{"clientName":"도우미"}}"""

    @Test
    fun activityNotificationAndSummaryKeepBothIdentities() = runTest {
        val http = HttpClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/me" -> respond("""{"login":"reader","owner":false}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
                "/api/activity" -> respond("""[{"id":1,"kind":"edited","actor":$actor,"at":"now"},{"id":2,"kind":"auto","actor":{"kind":"system"},"at":"now"}]""")
                else -> error("예상하지 않은 경로입니다.")
            }
        })
        val store = Store("unused", http, MemorySessionVault(SavedSession("https://docs.example", "test").encode()))
        try {
            store.restoreSession()
            val activities = store.activity("sample")
            assertEquals("person", activities.first().actorLogin)
            assertEquals("도우미", activities.first().actor)
            assertEquals("", activities.last().actorLogin)
            val document = Json.parseToJsonElement("""{"id":"1","path":"a","title":"b","updatedBy":$actor}""").jsonObject
            val updated = document.summary("sample")
            assertEquals("person", updated.updatedByLogin)
            assertEquals("도우미", updated.updatedBy)
            assertTrue(updated.updatedByAgent)
            val item = Json.parseToJsonElement(
                """{"id":"i","documentId":"1","space":{"slug":"sample"},"actor":$actor,"kind":"assigned_comment","createdAt":"now"}""",
            ).jsonObject.notification()
            assertEquals("assigned_comment", item.kind)
            assertEquals("person", item.actorLogin)
            assertEquals("도우미", item.actorAgent)
            val human = Json.parseToJsonElement("""{"id":"1","path":"a","title":"b","updatedBy":{"kind":"human","login":"sam"}}""")
            assertFalse(human.jsonObject.summary("sample").updatedByAgent)
            assertEquals("sam", human.jsonObject.summary("sample").updatedByLogin)
        } finally {
            store.close()
        }
    }

    @Test
    fun onlyPublicGitHubHostsReceiveRequestsAndCachedBytesAreIsolated() = runTest {
        var offline = false
        val client = HttpClient(MockEngine { request ->
            assertNull(request.headers[HttpHeaders.Cookie])
            assertNull(request.headers[HttpHeaders.Authorization])
            assertNull(request.headers["X-XSRF-TOKEN"])
            if (offline) error("오프라인")
            when (request.url.toString()) {
                "https://github.com/sample.png?size=40" -> respond(
                    "", HttpStatusCode.Found, headersOf("Location", "https://avatars.githubusercontent.com/u/1?s=40"),
                )
                "https://avatars.githubusercontent.com/u/1?s=40" ->
                    respond(byteArrayOf(1, 2, 3), headers = headersOf("Content-Type", "image/png"))
                else -> throw AssertionError("허용하지 않은 아바타 경로입니다.")
            }
        }) { followRedirects = false }
        try {
            val images = ActivityAvatars(client)
            val first = (1..4).map { async { images.load("sample") } }.awaitAll()
            first.forEach { assertTrue(it?.contentEquals(byteArrayOf(1, 2, 3)) == true) }
            first.first()!![0] = 9
            offline = true
            assertTrue(images.load("Sample")?.contentEquals(byteArrayOf(1, 2, 3)) == true)
            assertNull(images.load("offline"))
        } finally {
            client.close()
        }
    }

    @Test
    fun unsafeNamesUntrustedRedirectsAndInvalidContentFallBack() = runTest {
        val client = HttpClient(MockEngine { request ->
            assertEquals("github.com", request.url.host)
            when (request.url.encodedPath) {
                "/bad.png" -> respond("", HttpStatusCode.Found, headersOf("Location", "https://avatars.githubusercontent.com.evil.example/image"))
                "/page.png" -> respond("no", headers = headersOf("Content-Type", "text/html"))
                "/large.png" -> respond(ByteArray(131073), headers = headersOf("Content-Type", "image/jpeg"))
                else -> throw AssertionError("유효하지 않은 이름은 전송하지 않습니다.")
            }
        }) { followRedirects = false }
        try {
            val images = ActivityAvatars(client)
            for (name in listOf("", "../a", "a/b", "@person", "a?b", "bad", "page", "large")) {
                assertNull(images.load(name))
            }
        } finally {
            client.close()
        }
    }
}

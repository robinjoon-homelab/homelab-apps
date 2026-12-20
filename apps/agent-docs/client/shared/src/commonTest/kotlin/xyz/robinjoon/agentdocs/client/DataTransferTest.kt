package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class DataTransferTest {
    private suspend fun store(owner: Boolean = true): Store {
        val origin = "https://docs.example"
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/me" -> respond("""{"login":"reader","owner":$owner}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=test"))
                "/api/spaces/team/imports/folder" -> {
                    val body = request.body.toByteArray().decodeToString()
                    assertEquals(HttpMethod.Post, request.method)
                    assertTrue("notes/file.md" in body && "other.md" in body && "Markdown" in body)
                    assertFalse(" Markdown " in body)
                    respond("""{"files":[{"path":"notes/file.md","status":"created"},{"path":"other.md","status":"failed","code":"taken","relatedPath":"other"},{"path":"a.jpg","status":"skipped"}]}""")
                }
                "/api/spaces/bad/imports/folder" -> respond("""{"files":[{"path":"a.md","status":"unexpected"}]}""")
                "/api/spaces/blocked/imports/folder" -> respond("", HttpStatusCode.Forbidden)
                "/api/exports/workspace.zip" -> respond("workspace")
                "/api/spaces/team/export.zip" -> respond("team")
                "/api/spaces/missing/export.zip" -> respond(
                    """{"code":"export_incomplete","failedAsset":{"id":"a1","sha256":"abc"},"scanComplete":false}""",
                    HttpStatusCode.InternalServerError,
                )
                "/api/documents/doc/edit-statistics" -> respond(
                    """{"human":{"milliseconds":62000,"count":1},"agentExplicit":{"milliseconds":200,"count":2},"agentEstimated":{"milliseconds":300,"count":3},"openCount":4}""",
                )
                "/api/documents/bad/edit-statistics" -> respond("", HttpStatusCode.Forbidden)
                else -> throw AssertionError("예상하지 않은 경로입니다.")
            }
        }
        val vault = MemorySessionVault(SavedSession(origin, "session").encode())
        return Store("unused", HttpClient(engine), vault).also { assertEquals(SessionRestore.RESTORED, it.restoreSession()) }
    }

    @Test
    fun preservesPartialResultsAndRejectsAbsolutePaths() = runTest {
        val store = store()
        try {
            fun file(name: String) = DataFile(name, "text/markdown", "hello".encodeToByteArray())
            val rows = store.importData("team", " Markdown ", listOf(file("notes/file.md"), file("other.md"), DataFile("a.jpg", "image/jpeg", byteArrayOf(1))))
            assertEquals(listOf("created", "failed", "skipped"), rows.map { it.status })
            assertEquals(DataResult("other.md", "failed", "taken", "other"), rows[1])
            for (name in listOf("/Users/example/file.md", "../file.md", "C:/file.md", "a\\file.md")) {
                assertFailsWith<IllegalArgumentException> { store.importData("team", "MD", listOf(file(name))) }
            }
        } finally { store.close() }
    }

    @Test
    fun importFailureDoesNotReportSuccess() = runTest {
        val store = store()
        try {
            val files = listOf(DataFile("a.md", "text/markdown", byteArrayOf(1)))
            assertEquals("접근 권한이 없습니다.", assertFails { store.importData("blocked", "MD", files) }.message)
            assertEquals("가져오기 결과가 올바르지 않습니다.", assertFails { store.importData("bad", "MD", files) }.message)
        } finally { store.close() }
    }

    @Test
    fun separatesScopesAndExplainsIncompleteExport() = runTest {
        val store = store()
        try {
            assertEquals("workspace", store.exportData(null).decodeToString())
            assertEquals("team", store.exportData("team").decodeToString())
            val error = assertFails { store.exportData("missing") }.message.orEmpty()
            assertTrue("첨부 ID: a1" in error && "SHA256: abc" in error && "복구" in error)
        } finally { store.close() }
    }

    @Test
    fun memberCanReadStatisticsButCannotTransfer() = runTest {
        val store = store(false)
        try {
            assertFailsWith<IllegalStateException> { store.exportData(null) }
            assertFailsWith<IllegalStateException> { store.importData("team", "MD", emptyList()) }
            val stats = store.editStatistics("doc")
            assertEquals(DataStatistics(DataMeasure(62000, 1), DataMeasure(200, 2), DataMeasure(300, 3), 4), stats)
            assertFails { store.editStatistics("bad") }
        } finally { store.close() }
    }

    @Test
    fun separatesIdleIntervalsAtTwoMinutes() {
        val trace = DataTrace("tab", listOf(0L, 119999L, 239999L))
        assertEquals(2, trace.payload().getValue("intervals").jsonArray.size)
    }

    @Test
    fun failedSaveKeepsBatchAndNewInputSurvivesSuccessfulSave() = runTest {
        val doc = ClientDocument(ClientSummary("doc", "test", "p", "title"), 1, 1, "edit", emptyList())
        val time = DataInputTime()
        time.mark()
        var first: DataTrace? = null
        assertFails {
            time.save(doc) {
                first = it.inputTrace
                error("저장 실패")
            }
        }
        val saved = time.save(doc) {
            assertNotNull(first)
            assertSame(first, it.inputTrace)
            time.mark()
            it.copy(version = 2)
        }
        assertNull(saved.inputTrace)
        time.save(saved) {
            assertNotNull(it.inputTrace)
            assertNotSame(first, it.inputTrace)
            it.copy(version = 3)
        }
    }
}

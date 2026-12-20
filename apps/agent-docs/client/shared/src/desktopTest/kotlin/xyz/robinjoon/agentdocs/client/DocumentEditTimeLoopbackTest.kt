package xyz.robinjoon.agentdocs.client

import java.io.File
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

class DocumentEditTimeLoopbackTest {
    @Test
    fun headerAndContentEditsPreserveInputTime() {
        val jar = System.getenv("AGENT_DOCS_TEST_JAR")
        assumeTrue("테스트용 서버 JAR을 지정하지 않았습니다.", !jar.isNullOrBlank())
        LoopbackServer(File(requireNotNull(jar)), postgresCompatibility = true).use { server ->
            server.start()
            val store = Store(server.clientDirectory, vault = MemorySessionVault(), testOrigin = server.origin)
            try {
                runBlocking {
                    val login = store.startLogin(server.origin, "http://127.0.0.1:52401/oauth/callback")
                    store.completeLogin(login, server.callback(login, "fixture"))
                    store.createSpace("테스트", "sample", "")
                    verifyStatistics(store)
                    store.logout()
                }
            } finally {
                store.close()
            }
        }
    }

    private suspend fun verifyStatistics(store: ClientStore) {
        // 120초 유휴 한도를 지난 기록으로 검증해야 열린 구간이 집계에서 빠지지 않는다.
        val start = System.currentTimeMillis() - 300_000
        val first = store.create("sample", "문서", "원본")
        val title = first.copy(
            summary = first.summary.copy(title = "수정한 제목"),
            inputTrace = DataTrace(UUID.randomUUID().toString(), listOf(start, start + 4_000)),
        )
        val renamed = store.save(title)
        assertEquals(DataMeasure(4_000, 1), store.editStatistics(first.id).human)
        val block = EditorBlock("body0001", "paragraph", """{"id":"body0001","type":"paragraph","text":"본문"}""")
        val content = renamed.copy(
            blocks = listOf(block),
            inputTrace = DataTrace(UUID.randomUUID().toString(), listOf(start + 15_000, start + 18_000)),
        )
        val saved = store.save(content)
        assertEquals(listOf(block), store.open(first.id).blocks)
        assertEquals(DataMeasure(7_000, 2), store.editStatistics(first.id).human)
        store.save(saved.copy(inputTrace = content.inputTrace))
        assertEquals(DataMeasure(7_000, 2), store.editStatistics(first.id).human)
    }
}

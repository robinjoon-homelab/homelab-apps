package xyz.robinjoon.agentdocs.client.ui

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import xyz.robinjoon.agentdocs.client.AppLifecycle
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.ui.document.DocumentSession

/** 창을 닫기 직전에 입력한 내용이 다시 열었을 때도 남아 있는지 확인한다. */
class LocalStoreFlowTest {
    private val directory: File = createTempDirectory("agent-docs-flow").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        directory.deleteRecursively()
    }

    @Test
    fun `input typed just before closing is on disk after reopening`() = runBlocking {
        val store = ClientStore(directory.absolutePath)
        val id = store.documents("local").first().id
        val session = DocumentSession(store.open(id), scope, save = store::save, load = store::open)
        val lifecycle = AppLifecycle()
        lifecycle.attach(scope) { InputGuard(session::flush, session::saveNow, { "" }, {}) }

        val typed = session.blocks + paragraph("lastsecond", "닫기 직전 입력")
        session.edit(typed)
        val closed = CompletableDeferred<Unit>()
        lifecycle.requestClose { closed.complete(Unit) }
        withTimeout(10_000) { closed.await() }
        store.close()

        val reopened = ClientStore(directory.absolutePath)
        try {
            assertTrue(reopened.open(id).blocks.any { it.id == "lastsecond" })
        } finally {
            reopened.close()
        }
    }
}

package xyz.robinjoon.agentdocs.client.editor.media

import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class MediaPendingTest {
    @Test
    fun waitsForUploadsAndKeepsEditingWhenWorkChanges() = runTest {
        val pending = MediaPending()
        val first = CompletableDeferred<Unit>()
        launch(start = CoroutineStart.UNDISPATCHED) { pending.track { first.await() } }
        val ending = async(start = CoroutineStart.UNDISPATCHED) { pending.awaitReady() }
        assertFalse(ending.isCompleted)
        pending.track {}
        first.complete(Unit)
        assertFalse(ending.await())
        assertTrue(pending.awaitReady())
        pending.drawing = true
        assertFalse(pending.awaitReady())
    }

    @Test
    fun failedUploadPreventsFinishing() = runTest {
        val pending = MediaPending()
        val first = CompletableDeferred<Unit>()
        launch(start = CoroutineStart.UNDISPATCHED) {
            assertFails { pending.track { first.await(); error("첨부 실패") } }
        }
        val ending = async(start = CoroutineStart.UNDISPATCHED) { pending.awaitReady() }
        first.complete(Unit)
        assertFalse(ending.await())
    }
}

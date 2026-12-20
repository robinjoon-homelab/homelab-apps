package xyz.robinjoon.agentdocs.client.ui

import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/**
 * One thread for the app's coroutines and an ImageComposeScene, as the app runs them on its main thread. A scope on
 * Dispatchers.Default writes state while a frame measures, and a lazy list then sees its size change mid-layout.
 */
class RenderThread : AutoCloseable {
    private val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "render-test-ui").apply { isDaemon = true } }
    val dispatcher = executor.asCoroutineDispatcher()
    val scope = CoroutineScope(SupervisorJob() + dispatcher)

    /** Runs [block] on the thread, between the app's coroutines. */
    fun <T> run(block: () -> T): T = runBlocking(dispatcher) { block() }

    override fun close() {
        scope.cancel()
        dispatcher.close()
    }
}

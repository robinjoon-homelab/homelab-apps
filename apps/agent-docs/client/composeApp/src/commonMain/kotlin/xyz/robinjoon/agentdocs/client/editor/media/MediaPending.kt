package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.runtime.*
import kotlinx.coroutines.CompletableDeferred

/** 편집 종료를 요청한 뒤 시작된 업로드는 새 입력이므로 현재 종료 요청을 취소한다. */
class MediaPending {
    private val uploads = mutableStateListOf<CompletableDeferred<Boolean>>()
    private var generation = 0L
    internal var drawing by mutableStateOf(false)
    internal val busy get() = uploads.isNotEmpty()

    internal suspend fun track(action: suspend () -> Unit) {
        val result = CompletableDeferred<Boolean>()
        generation++
        uploads.add(result)
        try {
            action()
            result.complete(true)
        } finally {
            result.complete(false)
            uploads.remove(result)
        }
    }

    suspend fun awaitReady(): Boolean {
        if (drawing) return false
        val initial = generation
        val results = uploads.toList().map { it.await() }
        return results.all { it } && initial == generation && !drawing
    }
}

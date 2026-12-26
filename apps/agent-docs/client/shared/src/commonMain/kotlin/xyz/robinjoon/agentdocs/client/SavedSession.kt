package xyz.robinjoon.agentdocs.client

import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath

internal expect val systemFiles: FileSystem
internal expect fun lockDirectory(directory: String): AutoCloseable

@Serializable
internal class SavedSession(val origin: String, val cookie: String) {
    fun encode(): String = Json.encodeToString(this)

    companion object {
        fun decode(value: String): SavedSession = try {
            Json.decodeFromString<SavedSession>(value)
        } catch (_: IllegalArgumentException) {
            error("저장된 로그인 정보를 읽을 수 없습니다.")
        }
    }
}

internal class SessionChanged : IllegalStateException("다른 창에서 로그인 상태가 변경됐습니다. 다시 시작하세요.")
internal class SessionExpired : IllegalStateException("로그인 세션이 만료됐습니다. 다시 로그인하세요.")

// 값은 메모리에서만 다룬다. 세대는 저장된 비밀과 무관한 임의 식별자다.
internal class SessionSnapshot(val value: String?, var generation: String)

internal interface SessionGeneration {
    var generation: String
}

private class FileGeneration(directory: String) : SessionGeneration {
    val root = directory.toPath() / "session-lock"
    private val path = root / "generation"
    private val staged = root / "generation.tmp"

    override var generation: String
        get() {
            if (!systemFiles.exists(path)) generation = Uuid.random().toString()
            return systemFiles.read(path) { Uuid.parse(readUtf8()).toString() }
        }
        set(value) {
            systemFiles.write(staged) { writeUtf8(value) }
            systemFiles.atomicMove(staged, path)
        }
}

internal class SessionStorage(private val directory: String, injected: SessionVault?) {
    private val vault by lazy { injected ?: platformSessionVault(directory) }
    private val marker = injected as? SessionGeneration ?: FileGeneration(directory)

    suspend fun read(interactive: Boolean = false, cached: SessionSnapshot? = null): SessionSnapshot = guarded {
        val current = marker.generation
        if (cached?.generation == current) return@guarded cached
        val value = if (interactive) vault.read() else vault.readSilently()
        SessionSnapshot(value, current)
    }

    suspend fun registration() = guarded { SessionSnapshot(null, marker.generation) }

    suspend fun verify(expected: SessionSnapshot) = guarded { checkCurrent(expected) }

    private fun checkCurrent(expected: SessionSnapshot) {
        if (marker.generation != expected.generation) throw SessionChanged()
    }

    suspend fun replace(expected: SessionSnapshot, next: String?): SessionSnapshot = guarded {
        checkCurrent(expected)
        if (next == expected.value) return@guarded expected
        // 먼저 이전 창을 무효화한다. 저장 직후 앱이 종료돼도 이전 창이 세션을 되살리지 못한다.
        val generation = Uuid.random().toString()
        marker.generation = generation
        // 삭제가 실패해도 같은 창의 명시적 재시도는 허용한다.
        if (next == null) {
            expected.generation = generation
            vault.clear()
        } else {
            vault.write(next)
        }
        SessionSnapshot(next, generation)
    }

    private suspend fun <T> guarded(action: () -> T): T = lock.withLock {
        try {
            if (marker !is FileGeneration) return@withLock action()
            systemFiles.createDirectories(marker.root)
            lockDirectory(marker.root.toString()).use { action() }
        } catch (changed: SessionChanged) {
            throw changed
        } catch (locked: SessionUnlockRequired) {
            throw locked
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error("기기의 보안 저장소에 접근하지 못했습니다. 잠시 후 다시 시도하세요.")
        }
    }

    private companion object {
        val lock = Mutex()
    }
}

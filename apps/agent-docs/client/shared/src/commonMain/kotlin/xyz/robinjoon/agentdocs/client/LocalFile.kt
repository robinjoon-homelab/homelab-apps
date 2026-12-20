package xyz.robinjoon.agentdocs.client

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath

internal expect val systemFiles: FileSystem
internal expect fun lockDirectory(directory: String): AutoCloseable

internal class LocalFile(directory: String) {
    private val root = directory.toPath()
    private val path = root / "workspace.json"
    private val staging = root / "workspace.tmp"

    suspend fun <T> access(operation: suspend ClientWorkspace.() -> T): T = processLock.withLock {
        systemFiles.createDirectories(root)
        lockDirectory(root.toString()).use {
            val before = if (systemFiles.exists(path)) systemFiles.read(path) { readUtf8() } else null
            val data = decode(before)
            val result = operation(data)
            val after = Json.encodeToString(data)
            if (after != before) replace(after)
            result
        }
    }

    private suspend fun decode(raw: String?): LocalWorkspace {
        if (raw == null) return LocalWorkspace.sample()
        return try {
            Json.decodeFromString<LocalWorkspace>(raw).also { check(it.format == 1) { "지원하지 않는 저장 형식입니다." } }
        } catch (_: SerializationException) {
            error("로컬 데이터를 읽지 못했습니다. 기존 파일은 유지했습니다.")
        }
    }

    private fun replace(json: String) {
        systemFiles.openReadWrite(staging).use { file ->
            file.resize(0)
            val bytes = json.encodeToByteArray()
            file.write(0, bytes, 0, bytes.size)
            file.flush()
        }
        systemFiles.atomicMove(staging, path)
    }

    private companion object {
        val processLock = Mutex()
    }
}

package xyz.robinjoon.agentdocs.client

import okio.FileSystem
import java.io.File
import java.io.RandomAccessFile
import java.security.SecureRandom

internal actual val systemFiles: FileSystem get() = FileSystem.SYSTEM

internal actual fun lockDirectory(directory: String): AutoCloseable {
    val handle = RandomAccessFile(File(directory, "workspace.lock"), "rw")
    try {
        checkNotNull(handle.channel.tryLock()) { "다른 앱에서 저장 중입니다. 잠시 후 다시 시도하세요." }
        return handle
    } catch (failure: Exception) {
        handle.close()
        throw failure
    }
}

internal actual fun secureRandomBytes(): ByteArray = ByteArray(32).also(SecureRandom()::nextBytes)

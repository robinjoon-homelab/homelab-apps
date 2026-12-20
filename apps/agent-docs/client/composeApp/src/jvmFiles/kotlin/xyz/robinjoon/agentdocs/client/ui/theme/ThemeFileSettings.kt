package xyz.robinjoon.agentdocs.client.ui.theme

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The chosen theme as one word in `theme` under [root]; an unknown word reads as no choice. */
internal class ThemeFileSettings(private val root: File) : ThemeSettings {
    private val file = File(root, "theme")

    override suspend fun read(): ThemeMode? = lock.withLock {
        withContext(Dispatchers.IO) {
            if (!file.isFile) return@withContext null
            val word = file.readText().trim()
            ThemeMode.entries.firstOrNull { it.name == word }
        }
    }

    override suspend fun write(mode: ThemeMode) = lock.withLock {
        withContext(Dispatchers.IO) {
            val directory = Files.createDirectories(root.toPath())
            val temp = Files.createTempFile(directory, "theme-", ".tmp")
            try {
                temp.toFile().writeText(mode.name)
                Files.move(temp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temp)
            }
            Unit
        }
    }

    private companion object {
        val lock = Mutex()
    }
}

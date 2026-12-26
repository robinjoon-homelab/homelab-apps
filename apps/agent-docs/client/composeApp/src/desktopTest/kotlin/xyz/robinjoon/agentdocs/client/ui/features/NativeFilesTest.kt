package xyz.robinjoon.agentdocs.client.ui.features

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking

class NativeFilesTest {
    private fun temporaryFolder(block: suspend (Path) -> Unit) = runBlocking {
        val root = Files.createTempDirectory("native-files-")
        try {
            block(root)
        } finally {
            Files.walk(root).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }
    }

    @Test
    fun aPickedPictureKeepsItsNameTypeAndBytes() = temporaryFolder { root ->
        val path = Files.write(root.resolve("화면.png"), byteArrayOf(1, 2, 3))
        val file = readFile(path)
        assertEquals("화면.png" to "image/png", file.name to file.mediaType)
        assertContentEquals(byteArrayOf(1, 2, 3), file.bytes)
        Files.createSymbolicLink(root.resolve("link.png"), path)
        assertFailsWith<IllegalArgumentException> { readFile(root.resolve("link.png")) }
    }

    @Test
    fun emptyAndOversizedFilesAndUnsafeNamesAreRefused() = temporaryFolder { root ->
        val path = Files.createFile(root.resolve("test"))
        assertFailsWith<IllegalArgumentException> { readFile(path) }
        path.toFile().outputStream().channel.use { it.position(MAX_FILE_BYTES.toLong()).write(java.nio.ByteBuffer.wrap(byteArrayOf(1))) }
        assertFailsWith<IllegalArgumentException> { readFile(path) }
        for (invalid in listOf(".", "..", "/path", "a\\b", "a\nb")) {
            assertFailsWith<IllegalArgumentException> { safeFileName(invalid) }
        }
    }
}

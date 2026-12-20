package xyz.robinjoon.agentdocs.client.ui.features

import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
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
    fun folderKeepsRelativePathsAndSkipsSymlinks() = temporaryFolder { root ->
        val folder = Files.createDirectory(root.resolve("documents"))
        val note = Files.createDirectory(folder.resolve("한글")).resolve("메모.md")
        Files.writeString(note, "테스트")
        Files.createSymbolicLink(folder.resolve("link"), note)
        Files.createSymbolicLink(folder.resolve("loop"), root)
        val file = readFolder(folder).single()
        assertEquals("한글/메모.md", file.name)
        assertEquals("text/markdown", file.mediaType)
        assertEquals("테스트", file.bytes.decodeToString())
        assertFailsWith<IllegalArgumentException> { readFile(folder.resolve("link")) }
    }

    @Test
    fun invalidFileAndOversizedBatchNeverReturnPartialResults() = temporaryFolder { root ->
        val path = Files.createFile(root.resolve("test"))
        assertFailsWith<IllegalArgumentException> { readFile(path) }
        assertTrue(readFolder(root).single().bytes.isEmpty())
        path.toFile().outputStream().channel.use { it.position(MAX_FILE_BYTES.toLong()).write(java.nio.ByteBuffer.wrap(byteArrayOf(1))) }
        assertFailsWith<IllegalArgumentException> { readFolder(root) }
        val batch = FileBatch()
        val chunk = NativeFile("part", "application/octet-stream", ByteArray(1024 * 1024))
        repeat(21) { batch.add(chunk) }
        assertFailsWith<IllegalArgumentException> { batch.add(chunk) }
        for (invalid in listOf(".", "..", "/path", "a\\b", "a\nb")) {
            assertFailsWith<IllegalArgumentException> { safeFileName(invalid) }
        }
    }

    @Test
    fun saveReplacesBytesAndLeavesNoTemporaryFile() = temporaryFolder { root ->
        val file = Files.writeString(root.resolve("file"), "before")
        val expected = byteArrayOf(0, 1, 2)
        saveFile(file, expected)
        assertContentEquals(expected, Files.readAllBytes(file))
        assertEquals(1, root.toFile().listFiles()!!.size)
    }

    @Test
    fun droppedFilesAreCopiedAndPlainTextReachesTheEditor() = temporaryFolder { root ->
        assertNull(transferSource(StringSelection("text")))
        val file = Files.writeString(root.resolve("report.csv"), "a,b")
        val data = object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
            override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor
            override fun getTransferData(flavor: DataFlavor) = listOf(file.toFile())
        }
        val dropped = checkNotNull(transferSource(data))().single()
        assertEquals("report.csv", dropped.name)
        assertEquals("text/csv", dropped.mediaType)
        assertTrue(dropped.bytes.contentEquals("a,b".encodeToByteArray()))
    }

    @Test
    fun pastedImageRetainsTransparency() {
        val image = BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB)
        image.setRGB(1, 1, 0x80ff0000.toInt())
        val file = clipboardImage(image)
        assertEquals("image/png", file.mediaType)
        assertEquals(image.getRGB(1, 1), ImageIO.read(file.bytes.inputStream()).getRGB(1, 1))
    }
}

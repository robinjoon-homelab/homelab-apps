@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun Modifier.nativeFileInput(
    enabled: Boolean,
    onFile: (NativeFile) -> Unit,
    onError: (String) -> Unit,
): Modifier {
    if (!enabled) return this
    val picker = rememberNativeFiles()
    val scope = rememberCoroutineScope()
    val receive = rememberUpdatedState(onFile)
    val failure = rememberUpdatedState(onError)

    fun submit(load: suspend () -> List<NativeFile>) {
        scope.launch {
            try {
                load().forEach(receive.value)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failure.value((error as? IllegalArgumentException)?.message ?: "파일을 읽지 못했습니다.")
            }
        }
    }

    // 드롭이 끝나면 macOS가 전송 데이터를 회수하므로 파일 목록은 즉시 복사한다.
    fun accept(data: Transferable): Boolean = try {
        val source = transferSource(data)
        if (source != null) submit { withContext(Dispatchers.IO) { source() } }
        source != null
    } catch (_: Exception) {
        failure.value("파일을 가져오지 못했습니다.")
        true
    }

    val target = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent) = accept(event.awtTransferable)
        }
    }
    return dragAndDropTarget(
        shouldStartDragAndDrop = { supportsFiles(it.awtTransferable) },
        target = target,
    ).onPreviewKeyEvent {
        if (it.type != KeyEventType.KeyDown || !(it.isMetaPressed || it.isCtrlPressed) ||
            it.isShiftPressed || it.isAltPressed
        ) return@onPreviewKeyEvent false
        when (it.key) {
            Key.O -> {
                submit { listOfNotNull(picker.pick()) }
                true
            }
            Key.V -> try {
                Toolkit.getDefaultToolkit().systemClipboard.getContents(null)?.let(::accept) ?: false
            } catch (_: IllegalStateException) {
                failure.value("클립보드를 열지 못했습니다. 다시 시도하세요.")
                true
            }
            else -> false
        }
    }
}

private fun supportsFiles(data: Transferable) =
    data.isDataFlavorSupported(DataFlavor.javaFileListFlavor) || data.isDataFlavorSupported(DataFlavor.imageFlavor)

internal fun transferSource(data: Transferable): (suspend () -> List<NativeFile>)? {
    if (data.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
        val files = (data.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>()
        return {
            val batch = FileBatch()
            for (file in files) batch.add(readFile(file.toPath()))
            batch.result()
        }
    }
    if (data.isDataFlavorSupported(DataFlavor.imageFlavor)) {
        val image = data.getTransferData(DataFlavor.imageFlavor) as Image
        return { listOf(clipboardImage(image)) }
    }
    return null
}

internal fun clipboardImage(image: Image): NativeFile {
    val width = image.getWidth(null)
    val height = image.getHeight(null)
    require(width > 0 && height > 0 && width.toLong() * height <= 16_777_216) { "이미지 크기가 너무 큽니다." }
    val rendered = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val graphics = rendered.createGraphics()
    try {
        check(graphics.drawImage(image, 0, 0, null))
    } finally {
        graphics.dispose()
    }
    val bytes = ByteArrayOutputStream()
    check(ImageIO.write(rendered, "png", bytes))
    checkFileSize(bytes.size().toLong())
    return NativeFile("clipboard.png", "image/png", bytes.toByteArray())
}

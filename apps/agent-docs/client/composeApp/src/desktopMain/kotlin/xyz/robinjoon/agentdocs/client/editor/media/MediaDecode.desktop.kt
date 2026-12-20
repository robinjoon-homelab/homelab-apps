package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import kotlin.math.ceil

internal actual fun decodeMedia(bytes: ByteArray): ImageBitmap {
    val prefix = bytes.decodeToString(0, minOf(bytes.size, 512)).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
    if (!prefix.startsWith("<")) {
        return Image.makeFromEncoded(bytes).use { image ->
            require(image.width.toLong() * image.height <= 32_000_000)
            image.toComposeImageBitmap()
        }
    }
    return Data.makeFromBytes(bytes).use { data ->
        SVGDOM(data).use { dom ->
            require(dom.root != null)
            val size = dom.containerSize
            val width = size.x.takeIf { it > 0 } ?: 960f
            val height = size.y.takeIf { it > 0 } ?: 540f
            val scale = minOf(2f, 4096f / maxOf(width, height))
            dom.setContainerSize(width, height)
            Surface.makeRasterN32Premul(ceil(width * scale).toInt(), ceil(height * scale).toInt()).use { surface ->
                surface.canvas.clear(0)
                surface.canvas.scale(scale, scale)
                dom.render(surface.canvas)
                surface.makeImageSnapshot().use { it.toComposeImageBitmap() }
            }
        }
    }
}

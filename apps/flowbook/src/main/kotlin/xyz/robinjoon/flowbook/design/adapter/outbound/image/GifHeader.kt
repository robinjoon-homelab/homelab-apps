package xyz.robinjoon.flowbook.design.adapter.outbound.image

import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo

internal object GifHeader {
    private const val TRAILER = 0x3B

    fun read(image: ImageBytes): ImageInfo? {
        val complete = image.text(0, 6) in setOf("GIF87a", "GIF89a") && image.byte(image.size - 1) == TRAILER
        return if (complete) imageInfo(ImageFormat.GIF, image.little(6, 2), image.little(8, 2)) else null
    }
}

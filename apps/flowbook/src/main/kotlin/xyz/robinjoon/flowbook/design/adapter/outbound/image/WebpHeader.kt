package xyz.robinjoon.flowbook.design.adapter.outbound.image

import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo

internal object WebpHeader {
    private const val LOSSY_START = 0x9D012AL
    private const val LOSSLESS_START = 0x2F
    private const val FIRST_CHUNK = 12
    private const val FRAMING = 8L
    private const val SIDE_BITS = 14
    private const val SIDE = 0x3FFFL

    private val pictures = setOf("VP8 ", "VP8L", "ANMF")

    fun read(image: ImageBytes): ImageInfo? {
        val length = image.little(4, 4)
        if (image.text(0, 4) != "RIFF" || image.text(8, 4) != "WEBP" || length < 0 || length + 8 > image.size) return null
        return when (image.text(12, 4)) {
            "VP8 " -> lossy(image)
            "VP8L" -> lossless(image)
            "VP8X" -> extended(image)
            else -> null
        }
    }

    // 크기만 적고 그림은 넣지 않은 파일도 해독기는 빈 그림으로 받아 준다.
    private fun extended(image: ImageBytes): ImageInfo? {
        val chunks =
            generateSequence(
                FIRST_CHUNK,
            ) { at ->
                image
                    .little(at + 4, 4)
                    .takeIf { it >= 0 }
                    ?.let { at + FRAMING + it + it % 2 }
                    ?.toIntOrNull()
            }
        val drawn = chunks.takeWhile { it < image.size }.any { image.text(it, 4) in pictures }
        return if (drawn) imageInfo(ImageFormat.WEBP, image.little(24, 3) + 1, image.little(27, 3) + 1) else null
    }

    private fun Long.toIntOrNull(): Int? = if (this in 0..Int.MAX_VALUE) toInt() else null

    private fun lossy(image: ImageBytes): ImageInfo? =
        if (image.big(23, 3) == LOSSY_START) {
            imageInfo(ImageFormat.WEBP, image.little(26, 2) and SIDE, image.little(28, 2) and SIDE)
        } else {
            null
        }

    private fun lossless(image: ImageBytes): ImageInfo? {
        val sides = image.little(21, 4)
        if (image.byte(20) != LOSSLESS_START || sides < 0) return null
        return imageInfo(ImageFormat.WEBP, (sides and SIDE) + 1, ((sides shr SIDE_BITS) and SIDE) + 1)
    }
}

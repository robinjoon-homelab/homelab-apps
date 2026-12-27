package xyz.robinjoon.flowbook.design.adapter.outbound.image

import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo

internal object JpegHeader {
    private const val MARK = 0xFF
    private const val START = 0xFFD8L
    private const val END = "\u00FF\u00D9"
    private const val SCAN = 0xDA

    // 크기를 담은 조각. 사이에 낀 0xC4, 0xC8, 0xCC는 다른 표다.
    private val frames = (0xC0..0xCF).toSet() - setOf(0xC4, 0xC8, 0xCC)

    fun read(image: ImageBytes): ImageInfo? {
        if (image.big(0, 2) != START) return null
        var at = 2
        var found: ImageInfo? = null
        while (image.byte(at) == MARK) {
            val marker = image.byte(at + 1)
            val length = image.big(at + 2, 2)
            if (length < 2) return null
            if (marker in frames) found = imageInfo(ImageFormat.JPEG, image.big(at + 7, 2), image.big(at + 5, 2))
            at += 2 + length.toInt()
            // 뒤에는 압축한 그림이 이어진다. 끝 표시까지 있으면 잘리지 않은 것이다.
            if (marker == SCAN) return found?.takeIf { END in image.text(at, image.size - at) }
        }
        return null
    }
}

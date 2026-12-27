package xyz.robinjoon.flowbook.design.adapter.outbound.image

import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo

internal object PngHeader {
    private const val SIGNATURE = "\u0089PNG\r\n\u001a\n"
    private const val HEADER_LENGTH = 13L

    // 덩어리마다 길이 4바이트, 이름 4바이트, 검사합 4바이트가 붙는다.
    private const val FRAMING = 12

    fun read(image: ImageBytes): ImageInfo? {
        val header = image.text(0, SIGNATURE.length) == SIGNATURE && image.big(8, 4) == HEADER_LENGTH && image.text(12, 4) == "IHDR"
        return if (header && complete(image)) imageInfo(ImageFormat.PNG, image.big(16, 4), image.big(20, 4)) else null
    }

    private fun complete(image: ImageBytes): Boolean {
        var at = SIGNATURE.length
        var drawn = false
        while (true) {
            val length = image.big(at, 4)
            val name = image.text(at + 4, 4)
            if (length < 0 || at + FRAMING + length > image.size) return false
            if (name == "IEND") return drawn
            drawn = drawn || name == "IDAT"
            at += FRAMING + length.toInt()
        }
    }
}

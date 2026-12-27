package xyz.robinjoon.flowbook.design.adapter.outbound.image

import xyz.robinjoon.flowbook.design.application.port.output.ImageInspector
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo

/**
 * 파일 이름이나 보낸 쪽이 적은 형식을 믿지 않고 내용으로 형식과 크기를 정한다.
 *
 * 머리를 먼저 읽어 지나치게 큰 그림을 거른 뒤에 끝까지 풀어 본다. 순서가 바뀌면 작은 파일이 큰 그림으로 풀려 메모리가 모자란다.
 */
class DecodingImageInspector : ImageInspector {
    override fun inspect(bytes: ByteArray): ImageInfo? {
        val image = ImageBytes(bytes)
        return listOf(PngHeader::read, JpegHeader::read, GifHeader::read, WebpHeader::read)
            .firstNotNullOfOrNull { it(image) }
            ?.takeIf { it.width in 1..MAX_SIDE && it.height in 1..MAX_SIDE && it.width.toLong() * it.height <= MAX_PIXELS }
            ?.takeIf { ImageDecoder.decodes(it.format, bytes) }
    }

    companion object {
        private const val MAX_SIDE = 16_384

        /** 브라우저는 화소마다 4바이트를 쓴다. 이보다 크면 화면 하나를 여는 데 100MB가 넘는 메모리가 든다. */
        internal const val MAX_PIXELS = 25_000_000L
    }
}

internal fun imageInfo(
    format: ImageFormat,
    width: Long,
    height: Long,
): ImageInfo = ImageInfo(format, width.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), height.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())

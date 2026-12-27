package xyz.robinjoon.flowbook.design.adapter.outbound.image

import xyz.robinjoon.flowbook.design.application.port.output.ImageInspector
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo

/**
 * 파일 이름이나 보낸 쪽이 적은 형식을 믿지 않고 내용의 머리와 구조로 형식과 크기를 정한다.
 *
 * 그림을 풀지는 않는다. 작은 파일이 큰 그림으로 풀리면 서버의 메모리가 모자란다.
 */
class HeaderImageInspector : ImageInspector {
    override fun inspect(bytes: ByteArray): ImageInfo? {
        val image = ImageBytes(bytes)
        return listOf(PngHeader::read, JpegHeader::read, GifHeader::read, WebpHeader::read)
            .firstNotNullOfOrNull { it(image) }
            ?.takeIf { it.width in 1..MAX_SIDE && it.height in 1..MAX_SIDE }
    }

    private companion object {
        // 이보다 큰 그림은 5MB 안에 들어도 브라우저가 풀다가 멈출 수 있다.
        const val MAX_SIDE = 16_384
    }
}

internal fun imageInfo(
    format: ImageFormat,
    width: Long,
    height: Long,
): ImageInfo = ImageInfo(format, width.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), height.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())

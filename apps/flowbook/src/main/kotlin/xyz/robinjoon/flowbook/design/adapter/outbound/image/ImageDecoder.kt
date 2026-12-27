package xyz.robinjoon.flowbook.design.adapter.outbound.image

import com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import java.util.concurrent.Semaphore
import javax.imageio.ImageIO
import javax.imageio.ImageReader
import javax.imageio.stream.MemoryCacheImageInputStream

/**
 * 그림을 끝까지 풀어 본다. 머리만 맞고 내용이 깨진 파일은 화면에서 깨진 그림이 된다.
 *
 * 푼 화소는 듬성듬성 남겨 메모리를 아낀다. 그래도 해독기가 쓰는 메모리가 있어 한 번에 하나씩만 푼다.
 */
internal object ImageDecoder {
    private const val SAMPLED_SIDE = 64
    private val turn = Semaphore(1)

    // 잘린 JPEG는 남은 자리를 회색으로 채우고, 깨진 GIF는 그 화소를 건너뛰며 예외 대신 경고만 준다.
    private val damaged = listOf("premature end", "truncated file", "out-of-sequence code", "nothing to decode")

    fun decodes(
        format: ImageFormat,
        bytes: ByteArray,
    ): Boolean {
        turn.acquireUninterruptibly()
        try {
            return runCatching { decode(format, bytes) }.getOrDefault(false)
        } finally {
            turn.release()
        }
    }

    private fun decode(
        format: ImageFormat,
        bytes: ByteArray,
    ): Boolean {
        val reader = reader(format)
        var whole = true
        reader.addIIOReadWarningListener { _, warning -> if (damaged.any { it in warning.lowercase() }) whole = false }
        try {
            MemoryCacheImageInputStream(bytes.inputStream()).use { stream ->
                reader.setInput(stream, false, true)
                // 움직이는 그림은 장마다 크기가 따로 있고, 모두 세어야 파일 끝까지 읽는다.
                val drawable = reader.getNumImages(true) > 0 && fits(reader)
                if (drawable) draw(reader)
                return drawable && whole
            }
        } finally {
            reader.dispose()
        }
    }

    // 실행 파일 안에 묶인 라이브러리는 ImageIO가 스스로 찾지 못할 수 있어 WebP는 직접 만든다.
    private fun reader(format: ImageFormat): ImageReader =
        if (format == ImageFormat.WEBP) {
            WebPImageReaderSpi().createReaderInstance()
        } else {
            ImageIO.getImageReadersByFormatName(format.name).next()
        }

    private fun fits(reader: ImageReader): Boolean = reader.getWidth(0).toLong() * reader.getHeight(0) <= DecodingImageInspector.MAX_PIXELS

    private fun draw(reader: ImageReader) {
        val step = (maxOf(reader.getWidth(0), reader.getHeight(0)) / SAMPLED_SIDE).coerceAtLeast(1)
        val sampled = reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) }
        // CMYK로 저장한 사진은 색을 바꾸지 못해도 화소는 읽을 수 있다.
        if (reader.canReadRaster()) reader.readRaster(0, sampled) else reader.read(0, sampled)
    }
}

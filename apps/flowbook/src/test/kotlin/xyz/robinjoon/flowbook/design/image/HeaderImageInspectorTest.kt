package xyz.robinjoon.flowbook.design.image

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import xyz.robinjoon.flowbook.design.adapter.outbound.image.HeaderImageInspector
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo
import xyz.robinjoon.flowbook.support.Pictures
import java.nio.ByteBuffer

class HeaderImageInspectorTest {
    private val inspector = HeaderImageInspector()

    @ParameterizedTest
    @CsvSource("png,PNG", "jpg,JPEG", "gif,GIF")
    fun `내용에서 형식과 크기를 읽는다`(
        written: String,
        format: ImageFormat,
    ) {
        assertThat(inspector.inspect(Pictures.noise(37, format = written))).isEqualTo(ImageInfo(format, 37, 37))
    }

    @Test
    fun `WebP의 세 가지 머리를 모두 읽는다`() {
        val extended =
            "RIFF".toByteArray() + byteArrayOf(22, 0, 0, 0) + "WEBPVP8X".toByteArray() +
                byteArrayOf(10, 0, 0, 0, 0, 0, 0, 0, 0x2B, 1, 0, 0xC7.toByte(), 0, 0)

        assertThat(inspector.inspect(Pictures.lossyWebp)).isEqualTo(ImageInfo(ImageFormat.WEBP, 1, 1))
        assertThat(inspector.inspect(Pictures.losslessWebp)).isEqualTo(ImageInfo(ImageFormat.WEBP, 1, 1))
        assertThat(inspector.inspect(extended)).isEqualTo(ImageInfo(ImageFormat.WEBP, 300, 200))
    }

    @Test
    fun `이미지가 아니거나 잘린 파일은 거절한다`() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>"""
        val texts = listOf("", "<html></html>", svg, "GIF89a", "\u0089PNG\r\n\u001a\n", "RIFF", "\u00FF\u00D8\u00FF")

        for (text in texts) assertThat(inspector.inspect(text.toByteArray(Charsets.ISO_8859_1))).describedAs(text).isNull()
        for (format in listOf("png", "jpg", "gif")) {
            val whole = Pictures.noise(37, format = format)
            for (length in listOf(whole.size - 2, whole.size / 2, 30, 9)) {
                assertThat(inspector.inspect(whole.copyOf(length))).describedAs("$format $length").isNull()
            }
        }
        for (webp in listOf(Pictures.lossyWebp, Pictures.losslessWebp)) {
            assertThat(inspector.inspect(webp.copyOf(webp.size - 4))).isNull()
        }
    }

    @Test
    fun `길이를 거짓으로 적은 파일에 멈추거나 예외를 내지 않는다`() {
        val png = Pictures.noise(8)
        for (at in 8 until 60) {
            for (value in listOf(0, 0x7F, 0xFF)) {
                val broken = png.copyOf().also { it[at] = value.toByte() }
                assertThatCode { inspector.inspect(broken) }.describedAs("$at $value").doesNotThrowAnyException()
            }
        }
    }

    @Test
    fun `풀면 지나치게 커지는 그림은 거절한다`() {
        val png = Pictures.noise(8)
        val wide = png.copyOf().also { ByteBuffer.wrap(it).putInt(16, 16_385) }
        val largest = png.copyOf().also { ByteBuffer.wrap(it).putInt(16, 16_384) }

        assertThat(inspector.inspect(wide)).isNull()
        assertThat(inspector.inspect(largest)?.width).isEqualTo(16_384)
    }
}

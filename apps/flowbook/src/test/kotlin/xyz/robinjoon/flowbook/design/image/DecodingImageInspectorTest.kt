package xyz.robinjoon.flowbook.design.image

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import xyz.robinjoon.flowbook.design.adapter.outbound.image.DecodingImageInspector
import xyz.robinjoon.flowbook.design.domain.asset.ImageFormat
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo
import xyz.robinjoon.flowbook.support.Pictures
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.random.Random

class DecodingImageInspectorTest {
    private val inspector = DecodingImageInspector()

    @ParameterizedTest
    @CsvSource("png,PNG", "jpg,JPEG", "gif,GIF")
    fun `내용에서 형식과 크기를 읽는다`(
        written: String,
        format: ImageFormat,
    ) {
        assertThat(inspector.inspect(Pictures.noise(37, format = written))).isEqualTo(ImageInfo(format, 37, 37))
    }

    @Test
    fun `WebP의 세 가지 형식을 모두 읽는다`() {
        for ((kind, webp) in Pictures.webps) {
            assertThat(inspector.inspect(webp)).describedAs(kind).isEqualTo(ImageInfo(ImageFormat.WEBP, 24, 16))
        }
    }

    @Test
    fun `머리만 맞고 내용이 깨진 파일은 거절한다`() {
        for (format in listOf("png", "jpg", "gif")) {
            val whole = Pictures.noise(60, format = format)
            assertThat(inspector.inspect(spoiled(whole, whole.size / 3 until whole.size * 2 / 3))).describedAs(format).isNull()
            // 끝 표시까지 갖춰 구조는 온전해 보인다.
            assertThat(inspector.inspect(whole.copyOf(whole.size / 2) + whole.takeLast(12))).describedAs("$format 반쪽").isNull()
        }
        val lossless = Pictures.webps.getValue("lossless")
        assertThat(inspector.inspect(spoiled(lossless, 40 until lossless.size))).isNull()
        // 크기만 적고 그림은 넣지 않았다.
        val hollow = "RIFF".toByteArray() + byteArrayOf(22, 0, 0, 0) + Pictures.webps.getValue("extended").copyOfRange(8, 30)
        assertThat(inspector.inspect(hollow)).isNull()
    }

    private fun spoiled(
        whole: ByteArray,
        range: IntRange,
    ): ByteArray {
        val random = Random(9)
        return whole.copyOf().also { for (at in range) it[at] = random.nextInt().toByte() }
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
        for (webp in Pictures.webps.values) {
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
    fun `한 변이 길거나 화소가 2500만을 넘는 그림은 작은 파일이라도 거절한다`() {
        val largest = Pictures.flat(5_000, 5_000)
        val narrow = Pictures.flat(16_384, 20)

        assertThat(largest.size).isLessThan(100_000)
        assertThat(inspector.inspect(largest)).isEqualTo(ImageInfo(ImageFormat.PNG, 5_000, 5_000))
        assertThat(inspector.inspect(narrow)?.width).isEqualTo(16_384)
        assertThat(inspector.inspect(Pictures.flat(5_001, 5_000))).isNull()
        assertThat(inspector.inspect(Pictures.flat(16_385, 20))).isNull()
        // 첫 장은 작아도 브라우저는 머리에 적은 크기만큼 자리를 잡는다. 자리는 6바이트째부터 작은 자리가 먼저 온다.
        val canvas = Pictures.noise(37, format = "gif").also { byteArrayOf(0x70, 0x17, 0x70, 0x17).copyInto(it, 6) }
        assertThat(inspector.inspect(canvas)).isNull()
    }

    @Test
    fun `여러 그림을 함께 확인해도 모두 맞게 답한다`() {
        val files = List(8) { Pictures.noise(40, seed = it) } + List(8) { Pictures.noise(40, seed = it).copyOf(900) }

        val found =
            Executors.newFixedThreadPool(8).use { pool ->
                pool
                    .invokeAll(
                        files.map {
                            Callable { inspector.inspect(it) != null }
                        },
                    ).map { it.get() }
            }

        assertThat(found).isEqualTo(List(8) { true } + List(8) { false })
    }
}

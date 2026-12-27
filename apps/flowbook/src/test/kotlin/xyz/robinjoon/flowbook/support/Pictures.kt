package xyz.robinjoon.flowbook.support

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.random.Random

/** 시험에 쓰는 그림 파일. */
object Pictures {
    /** 압축되지 않는 그림이라 크기를 마음대로 정할 수 있다. */
    fun noise(
        side: Int,
        seed: Int = 1,
        format: String = "png",
    ): ByteArray {
        val random = Random(seed)
        val image = BufferedImage(side, side, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until side) for (x in 0 until side) image.setRGB(x, y, random.nextInt())
        return written(image, format)
    }

    /** 한 가지 색이라 크기에 견주어 아주 작은 파일이 된다. */
    fun flat(
        width: Int,
        height: Int,
        format: String = "png",
    ): ByteArray = written(BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY), format)

    /** 손실 압축, 무손실 압축, 투명도가 든 확장 형식. 모두 24x16이다. JDK에는 WebP를 쓰는 기능이 없다. */
    val webps: Map<String, ByteArray> =
        mapOf(
            "lossy" to
                "UklGRoIAAABXRUJQVlA4IHYAAACwAwCdASoYABAAPu1iqU2ppaOiMAgBMB2JY1efJah3+A7J8ArRQAD+77/sEkgXK6sIuZqWDH49vl+MIY7QI2" +
                "pKNu4AytsI2B33Nahif0+a0gsXBRdv2LLqGiEMNdB+94wOWAeH4zHRHpGNOAAGQEif+cCMAAAA",
            "extended" to
                "UklGRqwAAABXRUJQVlA4WAoAAAAQAAAAFwAADwAAQUxQSBIAAAAFDzAKERFCLJj4S7c/goj+R8xWUDggdAAAAHADAJ0BKhgAEAA+7WKpTamlo6" +
                "IwCAEwHYlK8+Pb+A/ZehkZoAD+77/sEkgXK6sIuYqVEyFJT912dG1gb+ABdW1P5/rgoWwriBfS7IkPZCYVrtgaMBJy8ilcUchdxWmtCISybxj8" +
                "cAAisZhColx2hYqpwAAA",
            "lossless" to
                "UklGRkQEAABXRUJQVlA4TDgEAAAvF8ADELkaRPQ/FgrSNmDmX/CfkEFQ07YR1L0kyh/fd7f1P1B05iP8wQNbAMCyUY2l7ex1O9v219+jrdnMVP" +
                "M38umwBQAwFE2trWzr8Gj8u23fZbsmr7qVdm172jZKDDWzFSwzM/z/j8wdg2E9rg+DjtxZrlchMACAnDj4USXwcZcpExaaXSrfzXpQPqr4frQ6" +
                "ZFhcOxi5lyDaRsFlBralbozq3nffsp3FjByk/MfZ/rfr4cNol12vfixcaSvrLido4a0U2U5yKUqu8cFNp94C/69K5q4+7oe9aW3l/8APh0x/LC" +
                "RTu1dV9kROK9CNdevo6s1qtUkuwZ5Dv8pq5ak6f7oxCoNRq9tzLueq0YzZ/0w5z30whvAjwWZnjAe2Z/f073PqKJNwhzThGMfRcQ9uJsPqPyxB" +
                "VM+m86/jnSS3iZCDGAjIQQ6Y9SaoOkjymwwK1MrS3qnUIwwqwdFp8K06y/t5K+CjSHZ0/5XZijdOZMGpazTfEivhu4lAb5zUkpS+dFX2qGqQKA" +
                "ZY6jQprZyiq7PpUcDvyduXmso2sEvCOCdwkZAmNZwbJIuxB3jtoj0Jx+PtKDHrfThvyyBYBvRFsSm7cENDm+0mQKmYUU7F6yFEb8/wXyqNV9jL" +
                "aBIFl/NNT3Hrdr1a1seZr1turkXiRn62x4Vpae88Fl4cVJ3+bACmvWRUsKiwvV5GylWnVhk5RaFr2L3bXhwlvDiYoXun3OLBbDJ5uZhbq0+McZ" +
                "rMJdUKGMwoVKLMdI2sHQ8D0/ql/p5wD1MVqobW2VBb7qgxUh73ouguwbfKoIxbm2x/ohscLdBl3VyQZiom+VuAOdhmIvmJ4KXqq+c+apfTJtb5" +
                "xHC8r/OB282/7fzYacNaFmXI0aaNvdj9XE92cd0+xcIZ+/mS8Tw1tTZaswGDglTVLYejyM6fBd/zhIlmU7R9xDUS+thBlTv1/rqn61HWmN1B+L" +
                "y/ietkCj3e+5dS9GdFY1rutYD+HdDJOvg9otLhGHd7g1JOPPz5ORleOVn5Z15t8iH6lV3IULPRTcJa88CbjN8mqdUuDLXH+14+1kUNpZlrfTsp" +
                "M3vpYvy711Hly7YiLTeLqzTrZeKwvjS291rWJJWXtYWIC5rp1f7FblCRxzsYmGj+m8TEfSEO8e3Y+/dVlUmlV6qF/mlm5T6MF3fM2S7dXs2eta" +
                "QhU+huk7gMwnIUbVgX/dxo+uHbuYQPtfeFfJUJL+fZjcOfLnQ6cWSvTVuXqC+zg+VcOK4z0iABMvy0rRRHFncPc7f7SWW9FvHIZF4k+6TWcZE2" +
                "6C+wQl0++s0+7t6mmchsLx8+VGFNcLfr3dw297+bpPlBN/9r36DWSvXtrWiLXUmSUcRKdheZNr10wHxrEu+XtbnfkhRodLbO3DqRN/HnjlcqTY" +
                "380LmSWthpFje8a4vN5OY2Dozo0DnumB+leh4=",
        ).mapValues { Base64.getDecoder().decode(it.value) }

    private fun written(
        image: BufferedImage,
        format: String,
    ): ByteArray = ByteArrayOutputStream().also { check(ImageIO.write(image, format, it)) }.toByteArray()
}

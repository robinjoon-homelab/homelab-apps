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
        return ByteArrayOutputStream().also { check(ImageIO.write(image, format, it)) }.toByteArray()
    }

    val lossyWebp: ByteArray = Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA")
    val losslessWebp: ByteArray = Base64.getDecoder().decode("UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==")
}

package xyz.robinjoon.flowbook.design.adapter.outbound.image

/** 범위를 벗어난 자리를 읽으면 -1이나 빈 글을 준다. 잘린 파일도 예외 없이 거절할 수 있다. */
internal class ImageBytes(
    private val data: ByteArray,
) {
    val size: Int get() = data.size

    fun text(
        at: Int,
        length: Int,
    ): String = if (at < 0 || at + length > size) "" else String(data, at, length, Charsets.ISO_8859_1)

    fun big(
        at: Int,
        length: Int,
    ): Long = number(at, length, at until at + length)

    fun little(
        at: Int,
        length: Int,
    ): Long = number(at, length, (at until at + length).reversed())

    fun byte(at: Int): Int = big(at, 1).toInt()

    private fun number(
        at: Int,
        length: Int,
        order: IntProgression,
    ): Long =
        if (at < 0 ||
            at + length > size
        ) {
            -1
        } else {
            order.fold(0L) { value, index -> (value shl Byte.SIZE_BITS) or (data[index].toLong() and 0xFF) }
        }
}

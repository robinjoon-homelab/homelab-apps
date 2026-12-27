package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo

interface ImageInspector {
    /** 내용으로 본 형식과 크기. 받는 형식이 아니거나 잘린 파일이면 null이다. */
    fun inspect(bytes: ByteArray): ImageInfo?
}

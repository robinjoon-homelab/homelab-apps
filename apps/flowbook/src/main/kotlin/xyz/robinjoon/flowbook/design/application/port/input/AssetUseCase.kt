package xyz.robinjoon.flowbook.design.application.port.input

import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.StoredImage
import xyz.robinjoon.flowbook.design.application.model.UploadTicket
import xyz.robinjoon.flowbook.design.domain.asset.Asset
import java.util.UUID

/** 이미지를 받고 내려준다. */
interface AssetUseCase {
    /** 파일 하나를 올릴 수 있는 일회용 허가를 준다. */
    fun grant(
        requester: Requester,
        space: String,
        description: String,
    ): UploadTicket

    /** 본문을 읽기 전에 부른다. 쓸 수 없는 허가면 [UploadClosedException]을 던진다. */
    fun requireOpen(secret: String)

    /** 이미지가 아니면 [NotAnImageException]을 던지고 허가는 남는다. */
    fun receive(
        secret: String,
        bytes: ByteArray,
    ): Asset

    fun find(
        requester: Requester,
        id: UUID,
    ): Asset

    fun load(
        requester: Requester,
        id: UUID,
    ): StoredImage
}

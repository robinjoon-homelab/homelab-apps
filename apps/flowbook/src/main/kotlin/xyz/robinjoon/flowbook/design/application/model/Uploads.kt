package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.asset.Asset
import java.time.Instant

/** 올리는 쪽에 한 번만 보여 주는 [secret]. 저장하지 않으므로 잃으면 새로 받는다. */
data class UploadTicket(
    val secret: String,
    val expiresAt: Instant,
) {
    override fun toString(): String = "UploadTicket(expiresAt=$expiresAt)"
}

/** 이미지 하나를 한 스페이스에 올려도 된다는 허가. */
data class UploadGrant(
    val secretHash: String,
    val space: SpaceId,
    val description: String,
    val login: String,
    val client: String?,
    val expiresAt: Instant,
)

class StoredImage(
    val asset: Asset,
    val bytes: ByteArray,
)

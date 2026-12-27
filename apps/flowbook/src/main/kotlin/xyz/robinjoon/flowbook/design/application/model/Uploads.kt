package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.asset.Asset
import xyz.robinjoon.flowbook.design.domain.asset.ImageInfo
import java.time.Instant
import java.util.UUID

/** 올리는 쪽에 한 번만 보여 주는 [secret]. 저장하지 않으므로 잃으면 새로 받는다. */
data class UploadTicket(
    val secret: String,
    val expiresAt: Instant,
) {
    override fun toString(): String = "UploadTicket(expiresAt=$expiresAt)"
}

/** 허가를 받은 에이전트. */
data class Uploader(
    val connection: UUID,
    val login: String,
    val client: String?,
)

/** 이미지 하나를 한 스페이스에 올려도 된다는 허가. 받은 연결이 끝나면 함께 끝난다. */
data class UploadGrant(
    val secretHash: String,
    val space: SpaceId,
    val description: String,
    val by: Uploader,
    val expiresAt: Instant,
)

class StoredImage(
    val asset: Asset,
    val bytes: ByteArray,
)

/** 끝까지 풀어 본 그림. */
class CheckedImage(
    val info: ImageInfo,
    val bytes: ByteArray,
)

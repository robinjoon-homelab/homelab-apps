package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.application.model.StoredImage
import xyz.robinjoon.flowbook.design.application.model.UploadGrant
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.asset.Asset
import java.time.Instant
import java.util.UUID

/** 올린 이미지. 한 번 더하면 바뀌지 않는다. */
interface AssetStore {
    /** [ids] 가운데 이 스페이스에 있는 것. */
    fun existing(
        space: SpaceId,
        ids: Set<UUID>,
    ): Set<UUID>

    /** 이 스페이스에 같은 내용이 이미 있으면 더하지 않고 있던 것을 준다. */
    fun add(
        image: StoredImage,
        grant: UploadGrant,
        at: Instant,
    ): Asset

    fun find(id: UUID): Asset?

    fun load(id: UUID): StoredImage?
}

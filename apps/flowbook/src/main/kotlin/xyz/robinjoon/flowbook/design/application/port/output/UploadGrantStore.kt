package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.application.model.UploadGrant
import java.time.Instant

interface UploadGrantStore {
    /** 만료된 허가를 함께 치운다. */
    fun add(
        grant: UploadGrant,
        now: Instant,
    )

    fun find(secretHash: String): UploadGrant?

    /** 저장을 마칠 때까지 같은 허가를 두 번 쓰지 못하게 한다. */
    fun lock(secretHash: String): UploadGrant?

    fun remove(secretHash: String)
}

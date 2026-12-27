package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.application.model.Revision
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.kit.Release

/** 발행한 디자인 시스템 버전. 한 번 더하면 바뀌지 않는다. */
interface ReleaseStore {
    fun find(
        space: SpaceId,
        version: Int,
    ): Release?

    fun add(
        space: SpaceId,
        release: Release,
        revision: Revision,
    )
}

package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.kit.Kit

interface KitRepository {
    fun find(space: SpaceId): Kit?

    /** 저장을 마칠 때까지 다른 요청이 같은 디자인 시스템을 고치지 못하게 한다. */
    fun lock(space: SpaceId): Kit?

    fun add(kit: Kit)

    fun save(kit: Kit)
}

package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.space.Space

interface SpaceRepository {
    fun find(id: SpaceId): Space?

    fun findBySlug(slug: String): Space?

    /** 저장을 마칠 때까지 다른 요청이 같은 스페이스를 고치지 못하게 한다. */
    fun lock(id: SpaceId): Space?

    /** 이름 순서다. [ids]가 null이면 모두 읽는다. */
    fun findAll(ids: Set<SpaceId>?): List<Space>

    /** slug가 겹치면 TakenException을 던진다. */
    fun add(space: Space)

    fun save(space: Space)
}

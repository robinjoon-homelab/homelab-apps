package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.application.model.FlowCard
import xyz.robinjoon.flowbook.design.application.model.FlowMark
import xyz.robinjoon.flowbook.design.application.model.FlowVersion
import xyz.robinjoon.flowbook.design.application.model.SpaceCard
import xyz.robinjoon.flowbook.design.application.model.SpaceHead
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.FlowId

/** 여러 루트를 본문 없이 모아 본다. 어느 것이든 자료의 양과 상관없이 정해진 수의 문장만 보낸다. */
interface BrowseStore {
    /** 이름 순서다. [ids]가 null이면 모두 읽는다. */
    fun spaces(ids: Set<SpaceId>?): List<SpaceCard>

    fun space(slug: String): SpaceHead?

    /** 휴지통에 없는 흐름을 경로 순서로 준다. */
    fun flows(space: SpaceId): List<FlowCard>

    /** 새 버전부터 준다. */
    fun releases(
        space: SpaceId,
        limit: Int,
    ): List<FlowVersion>

    /** 휴지통에 있으면 null이다. */
    fun mark(id: FlowId): FlowMark?
}

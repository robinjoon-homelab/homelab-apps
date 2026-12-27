package xyz.robinjoon.flowbook.design.application.port.input

import xyz.robinjoon.flowbook.design.application.model.FlowMark
import xyz.robinjoon.flowbook.design.application.model.FlowPage
import xyz.robinjoon.flowbook.design.application.model.FlowVersion
import xyz.robinjoon.flowbook.design.application.model.KitChoice
import xyz.robinjoon.flowbook.design.application.model.KitPage
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.SpaceCard
import xyz.robinjoon.flowbook.design.application.model.SpacePage
import xyz.robinjoon.flowbook.design.domain.flow.FlowId

/** 사람이 웹에서 보는 것. 휴지통에 있는 흐름은 없는 것처럼 답한다. */
interface BrowseUseCase {
    fun spaces(requester: Requester): List<SpaceCard>

    fun space(
        requester: Requester,
        slug: String,
    ): SpacePage

    fun kit(
        requester: Requester,
        slug: String,
        choice: KitChoice,
    ): KitPage

    /** [version]이 null이면 지금 버전이다. 예전 버전은 그 버전이 쓰던 디자인 시스템으로 본다. */
    fun flow(
        requester: Requester,
        id: FlowId,
        version: Int?,
    ): FlowPage

    /** 새 버전부터 준다. */
    fun versions(
        requester: Requester,
        id: FlowId,
    ): List<FlowVersion>

    /** 본문을 읽지 않는다. */
    fun mark(
        requester: Requester,
        id: FlowId,
    ): FlowMark
}

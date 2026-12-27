package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Frame
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.kit.Part
import xyz.robinjoon.flowbook.design.domain.kit.Token

/** 다른 요청이 먼저 바꾼 대상의 지금 값. 지워졌으면 값이 null이다. */
sealed interface CurrentValue {
    data class OfNode(
        val id: NodeId,
        val node: Node?,
    ) : CurrentValue

    data class OfBody(
        val node: NodeId,
        val body: BodyText?,
    ) : CurrentValue

    data class OfKitVersion(
        val version: Int?,
    ) : CurrentValue

    data class OfFrame(
        val frame: Frame,
    ) : CurrentValue

    data class OfPart(
        val id: PartId,
        val part: Part?,
    ) : CurrentValue

    data class OfToken(
        val name: String,
        val token: Token?,
    ) : CurrentValue
}

/** 저장한 본문을 다시 보낼 수 있는 형태로 옮긴 것. */
sealed interface BodyText {
    data class Screen(
        val body: List<Markup>,
    ) : BodyText

    data class State(
        val changes: List<StateOp>,
    ) : BodyText
}

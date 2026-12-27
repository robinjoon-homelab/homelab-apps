package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.flow.graph.Frame
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position

/** 상태가 화면과 다른 점 하나. 입력값의 형식은 부품을 찾은 뒤에 정한다. */
sealed interface StateOp {
    val target: ElementId

    data class Change(
        override val target: ElementId,
        val inputs: Map<String, String?>,
        val state: PartState?,
    ) : StateOp

    data class Hide(
        override val target: ElementId,
    ) : StateOp

    data class Show(
        override val target: ElementId,
    ) : StateOp

    data class Replace(
        override val target: ElementId,
        val body: List<Markup>,
    ) : StateOp

    data class Insert(
        override val target: ElementId,
        val position: Position,
        val body: List<Markup>,
    ) : StateOp
}

/** 요소의 이동을 바꾸는 값. 이동이 없으면 [stay]에 이유를 적는다. */
data class Going(
    val transitions: List<String>,
    val stay: String?,
)

/** 흐름을 고치는 연산 하나. */
sealed interface FlowOp {
    data class PutNode(
        val node: Node,
    ) : FlowOp

    data class Drop(
        val node: NodeId,
    ) : FlowOp

    /** [version]이 null이면 마지막에 발행한 버전을 쓴다. */
    data class UseKit(
        val version: Int?,
    ) : FlowOp

    data class UseFrame(
        val frame: Frame,
    ) : FlowOp

    data class DrawScreen(
        val node: NodeId,
        val body: List<Markup>,
    ) : FlowOp

    data class DrawState(
        val node: NodeId,
        val changes: List<StateOp>,
    ) : FlowOp

    data class SetElement(
        val node: NodeId,
        val element: ElementId,
        val inputs: Map<String, String?>,
        val state: PartState?,
        val going: Going?,
    ) : FlowOp

    data class Erase(
        val node: NodeId,
    ) : FlowOp
}

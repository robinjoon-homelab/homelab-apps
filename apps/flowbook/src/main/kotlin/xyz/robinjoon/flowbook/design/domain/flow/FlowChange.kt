package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.flow.graph.Frame
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.flow.screen.Connection
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId

sealed interface FlowChange {
    data class UseKit(
        val catalog: PartCatalog,
    ) : FlowChange

    data class UseFrame(
        val frame: Frame,
    ) : FlowChange

    /** 있으면 바꾸고 없으면 더한다. */
    data class PutNode(
        val node: Node,
    ) : FlowChange

    /** 본문은 노드에 붙어 있으므로 함께 지운다. */
    data class RemoveNode(
        val id: NodeId,
    ) : FlowChange

    /** 본문이 이미 있으면 통째로 바꾼다. */
    data class DrawBody(
        val node: NodeId,
        val body: Body,
    ) : FlowChange

    /** 화면 본문에 요소를 더하거나 바꾸거나 뺀다. 상태는 다른 점 목록을 통째로 바꾸므로 이 변경을 쓰지 않는다. */
    data class EditScreen(
        val node: NodeId,
        val edit: Edit,
    ) : FlowChange

    /** 본문에 있는 요소 하나만 고친다. 적은 입력값만 바꾸고 null은 지운다. [state]와 [connection]은 null이면 그대로 둔다. */
    data class SetElement(
        val node: NodeId,
        val element: ElementId,
        val inputs: Map<String, InputValue?> = emptyMap(),
        val state: PartState? = null,
        val connection: Connection? = null,
    ) : FlowChange

    data class EraseBody(
        val node: NodeId,
    ) : FlowChange
}

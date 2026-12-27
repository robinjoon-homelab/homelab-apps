package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body

sealed interface FlowChange {
    data class UseKit(
        val catalog: PartCatalog,
    ) : FlowChange

    data class AddNode(
        val node: Node,
    ) : FlowChange

    data class ReplaceNode(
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

    data class EraseBody(
        val node: NodeId,
    ) : FlowChange
}

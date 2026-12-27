package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.flow.graph.Frame
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.snapshot

/** 흐름에서 저장하는 내용. [kit]은 저장할 때 버전 번호만 남기고, 복원할 때 발행된 버전에서 다시 읽는다. */
data class FlowContent(
    val kit: PartCatalog? = null,
    val nodes: List<Node> = emptyList(),
    val bodies: Map<NodeId, Body> = emptyMap(),
    val frame: Frame = Frame.DESKTOP,
) {
    fun detached(): FlowContent =
        FlowContent(kit?.detached(), nodes.map(Node::detached).snapshot(), bodies.mapValues { it.value.detached() }.snapshot(), frame)
}

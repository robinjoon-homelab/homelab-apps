package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.Entries
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.snapshot

/** 여러 변경을 적용하는 동안만 쓰는 작업본. 판정은 모두 적용한 뒤 [Flow]가 한다. */
internal class FlowDraft(
    content: FlowContent,
) {
    private var kit = content.kit
    private val nodes = Entries(content.nodes.associateBy { it.id })
    private val bodies = Entries<NodeId, Body>(content.bodies)

    val findings: List<Finding> get() = nodes.findings + bodies.findings
    val content: FlowContent get() = FlowContent(kit, nodes.current.values.snapshot(), bodies.current)

    fun apply(change: FlowChange) {
        when (change) {
            is FlowChange.UseKit -> kit = change.catalog.detached()
            is FlowChange.AddNode -> nodes.add(change.node.id, change.node.detached())
            is FlowChange.ReplaceNode -> nodes.replace(change.node.id, change.node.detached())
            is FlowChange.RemoveNode -> removeNode(change.id)
            is FlowChange.DrawBody -> bodies.put(change.node, change.body.detached())
            is FlowChange.EraseBody -> bodies.remove(change.node)
        }
    }

    private fun removeNode(id: NodeId) {
        nodes.remove(id)
        bodies.discard(id)
    }
}

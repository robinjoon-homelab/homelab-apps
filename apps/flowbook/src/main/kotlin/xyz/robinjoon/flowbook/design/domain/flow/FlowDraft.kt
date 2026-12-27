package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.Entries
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementUpdate
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenRule
import xyz.robinjoon.flowbook.design.domain.flow.screen.unknownOnExemption
import xyz.robinjoon.flowbook.design.domain.snapshot

/** 여러 변경을 적용하는 동안만 쓰는 작업본. 판정은 모두 적용한 뒤 [Flow]가 한다. */
internal class FlowDraft(
    content: FlowContent,
) {
    private var kit = content.kit
    private var frame = content.frame
    private val nodes = Entries(content.nodes.associateBy { it.id })
    private val bodies = Entries<NodeId, Body>(content.bodies)
    private val problems = mutableListOf<Finding>()

    val findings: List<Finding> get() = nodes.findings + bodies.findings + problems
    val content: FlowContent get() = FlowContent(kit, nodes.current.values.snapshot(), bodies.current, frame)

    fun apply(change: FlowChange) {
        when (change) {
            is FlowChange.UseKit -> kit = change.catalog.detached()
            is FlowChange.UseFrame -> frame = change.frame
            is FlowChange.PutNode -> nodes.put(change.node.id, change.node.detached())
            is FlowChange.RemoveNode -> removeNode(change.id)
            is FlowChange.DrawBody -> draw(change)
            is FlowChange.SetElement -> setElement(change)
            is FlowChange.EraseBody -> bodies.remove(change.node)
        }
    }

    private fun removeNode(id: NodeId) {
        nodes.remove(id)
        bodies.discard(id)
    }

    private fun draw(change: FlowChange.DrawBody) {
        if (change.body.tooDeep()) {
            problems += Finding(ScreenRule.BODY_TOO_DEEP, listOf(change.node.value), listOf("${Body.MAX_DEPTH}"))
        } else {
            bodies.overwrite(change.node, change.body.detached())
        }
    }

    private fun setElement(change: FlowChange.SetElement) {
        val body = bodies[change.node]
        val updated = body?.let(ElementUpdate(change.element, change.inputs, change.state, change.connection)::on)
        val target = listOf(change.node.value, change.element.value)
        if (updated == null) {
            problems += Finding(IdRule.UNKNOWN_ID, target)
            return
        }
        bodies.overwrite(change.node, updated.detached())
        if (updated.placed().any { it.id == change.element && it is Exemption }) {
            problems += unknownOnExemption(target, change.inputs.keys, change.state)
        }
    }
}

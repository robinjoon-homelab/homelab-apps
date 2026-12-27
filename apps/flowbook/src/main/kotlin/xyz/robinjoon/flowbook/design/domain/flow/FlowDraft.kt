package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.Entries
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementUpdate
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenRule
import xyz.robinjoon.flowbook.design.domain.flow.screen.at
import xyz.robinjoon.flowbook.design.domain.flow.screen.edited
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
    private val settings = mutableSetOf<String>()

    val findings: List<Finding> get() = nodes.findings + bodies.findings + problems
    val content: FlowContent get() = FlowContent(kit, nodes.current.values.snapshot(), bodies.current, frame)

    fun apply(change: FlowChange) {
        when (change) {
            is FlowChange.UseKit -> kit = change.catalog.detached().also { once("use_kit") }
            is FlowChange.UseFrame -> frame = change.frame.also { once("frame") }
            is FlowChange.PutNode -> nodes.put(change.node.id, change.node.detached())
            is FlowChange.RemoveNode -> removeNode(change.id)
            is FlowChange.DrawBody -> draw(change)
            is FlowChange.EditScreen -> edit(change)
            is FlowChange.SetElement -> setElement(change)
            is FlowChange.EraseBody -> bodies.remove(change.node)
        }
    }

    private fun removeNode(id: NodeId) {
        nodes.remove(id)
        bodies.discard(id)
    }

    private fun once(setting: String) {
        if (!settings.add(setting)) problems += Finding(IdRule.DUPLICATE_ID, listOf(setting))
    }

    private fun draw(change: FlowChange.DrawBody) {
        if (fits(change.node, change.body)) bodies.put(change.node, change.body.detached())
    }

    private fun edit(change: FlowChange.EditScreen) {
        val body = bodies[change.node]
        if (body is ScreenBody) {
            val edited = body.edited(listOf(change.edit))
            problems += edited.findings.map { it.at(change.node) }
            if (edited.body != null) bodies.revise(change.node, edited.body.detached())
        } else {
            val rule = if (body == null) IdRule.UNKNOWN_ID else ScreenRule.BODY_NOT_ALLOWED
            problems += Finding(rule, listOf(change.node.value, change.edit.target.value))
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
        if (fits(change.node, updated)) bodies.revise(change.node, updated.detached())
        if (updated.placed().any { it.id == change.element && it is Exemption }) {
            problems += unknownOnExemption(target, change.inputs.keys, change.state)
        }
    }

    private fun fits(
        node: NodeId,
        body: Body,
    ): Boolean {
        val excess = body.excess() ?: return true
        problems += excess.at(node)
        return false
    }
}

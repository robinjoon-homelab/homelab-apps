package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.FlowOp
import xyz.robinjoon.flowbook.design.application.model.Going
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding
import xyz.robinjoon.flowbook.design.application.model.Markup
import xyz.robinjoon.flowbook.design.application.model.StateOp
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.StageRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.flow.screen.Connection
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.edited

/** 연산을 도메인의 변경으로 옮긴 결과. [problems]가 있으면 적용하지 않는다. */
internal class FlowPlan(
    val changes: List<FlowChange>,
    val problems: List<LocatedFinding>,
)

/**
 * 연산 목록을 도메인의 변경으로 옮긴다. 부품 이름과 입력값 형식은 이번 요청이 끝났을 때 쓰게 될 [catalog]로 정한다.
 *
 * 상태는 같은 요청에서 새로 그린 화면의 요소도 가리킬 수 있으므로 화면을 먼저 옮긴다.
 */
internal class FlowOpReader(
    private val flow: Flow,
    private val catalog: PartCatalog?,
    private val ops: List<FlowOp>,
) {
    private val problems = mutableListOf<LocatedFinding>()
    private val changes = arrayOfNulls<FlowChange>(ops.size)
    private val bodies = flow.content.bodies.toMutableMap()
    private val owners =
        (flow.content.nodes + ops.filterIsInstance<FlowOp.PutNode>().map { it.node })
            .mapNotNull { node -> (node.kind as? NodeKind.State)?.let { node.id to it.screen } }
            .toMap()

    fun read(): FlowPlan {
        ops.forEachIndexed { index, op ->
            if (op is FlowOp.DrawScreen) draw(index, op.node, screen(index, op))
            if (op is FlowOp.EditScreen) changes[index] = edit(index, op)
        }
        ops.forEachIndexed { index, op -> if (op is FlowOp.DrawState) draw(index, op.node, state(index, op)) }
        return FlowPlan(ops.mapIndexedNotNull { index, op -> changes[index] ?: change(index, op) }, problems)
    }

    private fun draw(
        index: Int,
        node: NodeId,
        body: Body,
    ) {
        bodies[node] = body
        changes[index] = FlowChange.DrawBody(node, body)
    }

    private fun change(
        index: Int,
        op: FlowOp,
    ): FlowChange? =
        when (op) {
            is FlowOp.PutNode -> FlowChange.PutNode(op.node)
            is FlowOp.Drop -> FlowChange.RemoveNode(op.node)
            is FlowOp.UseKit -> useKit(index, op)
            is FlowOp.UseFrame -> FlowChange.UseFrame(op.frame)
            is FlowOp.SetElement -> set(op)
            is FlowOp.Erase -> FlowChange.EraseBody(op.node)
            is FlowOp.DrawScreen, is FlowOp.DrawState, is FlowOp.EditScreen -> error("Bodies are read first.")
        }

    private fun set(op: FlowOp.SetElement) =
        FlowChange.SetElement(op.node, op.element, typed(op.node, op.element, op.inputs), op.state, op.going?.connection())

    private fun useKit(
        index: Int,
        op: FlowOp.UseKit,
    ): FlowChange? {
        if (catalog != null && (op.version == null || op.version == catalog.version)) return FlowChange.UseKit(catalog)
        problems += LocatedFinding(Finding(StageRule.KIT_MISSING, values = listOfNotNull(op.version?.toString())), index)
        return null
    }

    private fun screen(
        index: Int,
        op: FlowOp.DrawScreen,
    ): Body = ScreenBody(elements(index, op.node, op.body, explicit(op.body) + placedByStates(op.node)))

    // 뒤의 연산이 새로 넣은 요소를 가리킬 수 있게 적용한 결과를 남긴다.
    private fun edit(
        index: Int,
        op: FlowOp.EditScreen,
    ): FlowChange {
        val body = bodies[op.node]
        val taken = explicit(op.change.body()) + body?.let(::placed).orEmpty() + placedByStates(op.node)
        val reader = MarkupReader(op.node, catalog, ElementIds(taken))
        val edit = edit(op.change, reader, body)
        problems += reader.problems.map { LocatedFinding(it, index) }
        (body as? ScreenBody)?.edited(listOf(edit))?.body?.let { bodies[op.node] = it }
        return FlowChange.EditScreen(op.node, edit)
    }

    // 이미 있는 상태가 만든 ID와도 겹치지 않게 한다.
    private fun placedByStates(screen: NodeId): Set<String> =
        owners
            .filterValues { it == screen }
            .keys
            .mapNotNull { flow.content.bodies[it] }
            .flatMap(::placed)
            .toSet()

    private fun state(
        index: Int,
        op: FlowOp.DrawState,
    ): Body {
        val screen = owners[op.node]?.let(bodies::get)
        val bodiesOfOps = op.changes.flatMap { it.body() }
        val reader = MarkupReader(op.node, catalog, ElementIds(explicit(bodiesOfOps) + screen?.let(::placed).orEmpty()))
        val edits = op.changes.map { edit(it, reader, screen) }
        problems += reader.problems.map { LocatedFinding(it, index) }
        return StateBody(edits)
    }

    private fun edit(
        op: StateOp,
        reader: MarkupReader,
        screen: Body?,
    ): Edit =
        when (op) {
            is StateOp.Change -> Edit.Change(op.target, typed(partOf(screen, op.target), op.inputs), op.state)
            is StateOp.Hide -> Edit.Hide(op.target)
            is StateOp.Show -> Edit.Show(op.target)
            is StateOp.Replace -> Edit.Replace(op.target, reader.read(op.body))
            is StateOp.Insert -> Edit.Insert(op.target, op.position, reader.read(op.body))
        }

    private fun elements(
        index: Int,
        node: NodeId,
        body: List<Markup>,
        taken: Set<String>,
    ): List<Element> {
        val reader = MarkupReader(node, catalog, ElementIds(taken))
        val elements = reader.read(body)
        problems += reader.problems.map { LocatedFinding(it, index) }
        return elements
    }

    private fun typed(
        node: NodeId,
        element: ElementId,
        inputs: Map<String, String?>,
    ): Map<String, InputValue?> {
        val part = partOf(bodies[node], element) ?: partOf(owners[node]?.let(bodies::get), element)
        return typed(part, inputs)
    }

    private fun typed(
        part: PartUse?,
        inputs: Map<String, String?>,
    ): Map<String, InputValue?> {
        val spec = part?.let { catalog?.part(it.part) }
        return inputs.mapValues { (name, value) -> value?.let { MarkupReader.typed(spec?.input(name)?.type, it) } }
    }

    private fun partOf(
        body: Body?,
        element: ElementId,
    ): PartUse? = body?.placed()?.firstOrNull { it.id == element } as? PartUse

    private fun placed(body: Body): Set<String> = body.placed().map { it.id.value }.toSet()

    private fun explicit(body: List<Markup>): Set<String> =
        body
            .flatMap(Markup::flattened)
            .mapNotNull {
                it.attributes[MarkupReader.EL]
            }.toSet()

    private fun StateOp.body(): List<Markup> =
        when (this) {
            is StateOp.Replace -> body
            is StateOp.Insert -> body
            else -> emptyList()
        }

    private fun Going.connection() = Connection(transitions.map(::TransitionId), stay)
}

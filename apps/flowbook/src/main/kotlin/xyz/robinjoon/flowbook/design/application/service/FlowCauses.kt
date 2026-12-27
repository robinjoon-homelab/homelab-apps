package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.FlowOp
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.LimitRule
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.asset.AssetRule
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.StageRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.StructureRule
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenRule
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody

/**
 * 거절이 어느 연산 때문인지 찾는다.
 *
 * 번호가 틀리면 에이전트가 멀쩡한 연산을 고친다. 원인이 될 수 있는 연산이 여럿이면 고르지 않고 번호를 뺀다.
 */
internal class FlowCauses(
    private val ops: List<FlowOp>,
    private val plan: FlowPlan,
    private val flow: Flow,
    private val catalog: PartCatalog?,
) {
    private val owners =
        (flow.content.nodes + ops.filterIsInstance<FlowOp.PutNode>().map { it.node })
            .mapNotNull { node -> (node.kind as? NodeKind.State)?.let { node.id.value to it.screen.value } }
            .toMap()

    fun locate(
        findings: List<Finding>,
        known: Collection<Finding>,
    ): List<LocatedFinding> {
        val located = findings.map { LocatedFinding(it, cause(it, known), alternatives(it)) }
        val (upgrade, others) = located.partition { it.op != null && ops[it.op] is FlowOp.UseKit }
        return upgrade.groupBy(::similarity).values.map { same ->
            same.first().copy(part = partOf(same.first().finding), count = same.size)
        } +
            others
    }

    // 디자인 시스템을 바꾸면 부품 하나가 화면 수백 곳에서 같은 까닭으로 걸린다. 자리마다 알리면 무엇을 고칠지 보이지 않는다.
    private fun similarity(found: LocatedFinding): List<Any?> =
        listOf(found.finding.rule, partOf(found.finding), found.finding.target.getOrNull(2), found.finding.values)

    private fun partOf(finding: Finding): PartId? {
        val (node, element) = finding.target.takeIf { it.size > 1 } ?: return null
        val drawn = flow.drawn(NodeId(node))?.placed().orEmpty()
        return (drawn.firstOrNull { it.id.value == element } as? PartUse)?.part
    }

    private fun cause(
        finding: Finding,
        known: Collection<Finding>,
    ): Int? {
        val suspects = suspects(finding)
        if (suspects.isNotEmpty()) return suspects.singleOrNull()
        return 0.takeIf { ops.size == 1 && finding !in known }
    }

    private fun suspects(finding: Finding): List<Int> {
        val node = finding.target.firstOrNull() ?: return settings(finding)
        return when (val rule = finding.rule) {
            is ScreenRule -> drawing(finding, node).ifEmpty { around(rule, node) }
            is AssetRule -> drawing(finding, node)
            is IdRule, is LimitRule -> written(finding, node)
            GapRule.UNREACHABLE -> emptyList()
            GapRule.TARGET_MISSING, StructureRule.STATE_WITHOUT_SCREEN -> planning(node) + planning(finding.values.first())
            StageRule.ROLE_MISSING -> planning(node) + upgrading()
            else -> planning(node)
        }
    }

    private fun written(
        finding: Finding,
        node: String,
    ): List<Int> =
        when {
            finding.target.size > 1 -> naming(finding, node)
            finding.rule == IdRule.DUPLICATE_ID -> repeating(node)
            finding.rule is LimitRule -> drawing(finding, node)
            else -> touching(node)
        }

    private fun settings(finding: Finding): List<Int> = if (finding.rule == StageRule.KIT_MISSING) upgrading() else emptyList()

    // 본문을 그린 연산이 여럿이면 그 요소를 적은 연산만 남긴다.
    private fun drawing(
        finding: Finding,
        node: String,
    ): List<Int> {
        val drawing = touching(node).filter { ops[it].draws }
        val element = finding.target.getOrNull(1) ?: return drawing
        return drawing.filter { names(it, element) }.ifEmpty { drawing }
    }

    private fun naming(
        finding: Finding,
        node: String,
    ): List<Int> {
        val name = finding.target[1]
        return touching(node).filter { names(it, name) }.ifEmpty { touching(node).filter { ops[it].draws } }
    }

    /** 본문을 그리지 않았는데 본문이 걸렸다면 화면, 노드, 디자인 시스템 가운데 그 규칙에 영향을 주는 것이 바뀐 것이다. */
    private fun around(
        rule: ScreenRule,
        node: String,
    ): List<Int> {
        val screen = owners[node]
        val redrawn = screen?.let { owner -> touching(owner).filter { ops[it].draws } }.orEmpty()
        val planned = if (rule in graphRules) listOfNotNull(node, screen).flatMap(::planning) else emptyList()
        return redrawn + planned + if (rule in kitRules) upgrading() else emptyList()
    }

    // 뒤에 온 것이 앞에 온 것을 없앤다. 노드와 본문이 모두 되풀이됐으면 어느 쪽인지 알 수 없다.
    private fun repeating(node: String): List<Int> {
        val pairs = listOf(planning(node), touching(node) - planning(node).toSet()).filter { it.size > 1 }
        return listOfNotNull(pairs.singleOrNull()?.last())
    }

    private fun touching(node: String): List<Int> = ops.indices.filter { nodeOf(ops[it]) == node }

    private fun planning(node: String): List<Int> = touching(node).filter { ops[it] is FlowOp.PutNode || ops[it] is FlowOp.Drop }

    private fun upgrading(): List<Int> = ops.indices.filter { ops[it] is FlowOp.UseKit }

    private fun names(
        index: Int,
        name: String,
    ): Boolean =
        when (val change = plan.changes[index]) {
            is FlowChange.PutNode -> {
                change.node.transitions.any { it.id.value == name } || name == NAME || name == PURPOSE ||
                    change.node.skips.keys
                        .any { it.name == name }
            }

            is FlowChange.DrawBody -> {
                change.body.placed().any { it.id.value == name } ||
                    (change.body as? StateBody)?.edits.orEmpty().any { it.target.value == name }
            }

            is FlowChange.EditScreen -> {
                change.edit.target.value == name || StateBody(listOf(change.edit)).placed().any { it.id.value == name }
            }

            is FlowChange.SetElement -> {
                change.element.value == name
            }

            else -> {
                false
            }
        }

    private fun nodeOf(op: FlowOp): String? =
        when (op) {
            is FlowOp.PutNode -> op.node.id.value
            is FlowOp.Drop -> op.node.value
            is FlowOp.UseKit -> null
            is FlowOp.UseFrame -> null
            is FlowOp.DrawScreen -> op.node.value
            is FlowOp.DrawState -> op.node.value
            is FlowOp.EditScreen -> op.node.value
            is FlowOp.SetElement -> op.node.value
            is FlowOp.Erase -> op.node.value
        }

    private val FlowOp.draws
        get() = this is FlowOp.DrawScreen || this is FlowOp.DrawState || this is FlowOp.EditScreen || this is FlowOp.SetElement

    // 예외가 거절됐을 때 조각과 역할이 맞는 부품을 알려 주면 에이전트가 디자인 시스템을 다시 읽지 않아도 된다.
    private fun alternatives(finding: Finding): List<String> {
        if (catalog == null || finding.rule !in exemptionRules) return emptyList()
        val drawn =
            plan.changes
                .filterIsInstance<FlowChange.DrawBody>()
                .filter { it.node.value == finding.target.first() }
                .flatMap { it.body.placed() }
                .filterIsInstance<Exemption>()
                .filter { finding.target.size == 1 || it.id.value == finding.target[1] }
        val roles = drawn.flatMap { it.pieces }.flatMap { PieceForm.of(it.kind).roles }.distinct()
        val tried = drawn.flatMap { it.reviewed }.toSet()
        return roles
            .flatMap { role ->
                catalog.parts.filter { it.role == role && it.id !in tried }
            }.map { it.id.value }
            .take(MAX_ALTERNATIVES)
    }

    private companion object {
        const val MAX_ALTERNATIVES = 3
        const val NAME = "name"
        const val PURPOSE = "purpose"
        val exemptionRules =
            setOf(
                ScreenRule.EXEMPTION_REVIEW_MISSING,
                ScreenRule.EXEMPTION_RATIO_EXCEEDED,
                ScreenRule.EXEMPTION_REPEATED,
            )

        /** 노드의 종류나 이동을 바꾸면 달라지는 판정. */
        val graphRules =
            setOf(
                ScreenRule.BODY_NOT_ALLOWED,
                ScreenRule.SCREEN_BODY_MISSING,
                ScreenRule.CONNECTION_MISSING,
                ScreenRule.FOREIGN_TRANSITION,
                ScreenRule.EXEMPTION_REPEATED,
            )

        /** 부품의 계약을 바꾸면 달라지는 판정. */
        val kitRules =
            setOf(
                ScreenRule.EMPTY_BODY,
                ScreenRule.SAME_AS_SCREEN,
                ScreenRule.UNKNOWN_PART,
                ScreenRule.UNKNOWN_INPUT,
                ScreenRule.INPUT_MISMATCH,
                ScreenRule.INPUT_MISSING,
                ScreenRule.STATE_NOT_SUPPORTED,
                ScreenRule.UNKNOWN_SLOT,
                ScreenRule.ROLE_NOT_ACCEPTED,
                ScreenRule.CONNECTION_MISSING,
                ScreenRule.EXEMPTION_RATIO_EXCEEDED,
            )
    }
}

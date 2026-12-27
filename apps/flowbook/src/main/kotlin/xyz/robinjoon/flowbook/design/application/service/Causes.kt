package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.FlowOp
import xyz.robinjoon.flowbook.design.application.model.KitOp
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenRule
import xyz.robinjoon.flowbook.design.domain.kit.KitChange

/** 거절이 어느 연산 때문인지 찾는다. 같은 대상을 건드린 연산이 여럿이면 고르지 않는다. */
internal class FlowCauses(
    private val ops: List<FlowOp>,
    private val plan: FlowPlan,
    private val catalog: PartCatalog?,
) {
    fun locate(
        findings: List<Finding>,
        known: Collection<Finding>,
    ): List<LocatedFinding> = findings.map { LocatedFinding(it, cause(it, known), alternatives(it)) }

    private fun cause(
        finding: Finding,
        known: Collection<Finding>,
    ): Int? {
        val touching = ops.indices.filter { nodeOf(ops[it]) == finding.target.firstOrNull() }
        val drawing = touching.filter { ops[it].draws }
        val likely = if (finding.rule is ScreenRule) drawing.ifEmpty { touching } else (touching - drawing.toSet()).ifEmpty { touching }
        if (likely.isNotEmpty()) return likely.singleOrNull()
        return 0.takeIf { ops.size == 1 && finding !in known }
    }

    private fun nodeOf(op: FlowOp): String? =
        when (op) {
            is FlowOp.PutNode -> op.node.id.value
            is FlowOp.Drop -> op.node.value
            is FlowOp.UseKit -> null
            is FlowOp.UseFrame -> null
            is FlowOp.DrawScreen -> op.node.value
            is FlowOp.DrawState -> op.node.value
            is FlowOp.SetElement -> op.node.value
            is FlowOp.Erase -> op.node.value
        }

    private val FlowOp.draws get() = this is FlowOp.DrawScreen || this is FlowOp.DrawState || this is FlowOp.SetElement

    // 예외가 거절됐을 때 조각과 역할이 맞는 부품을 알려 주면 에이전트가 디자인 시스템을 다시 읽지 않아도 된다.
    private fun alternatives(finding: Finding): List<PartId> {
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
        return roles.flatMap { role -> catalog.parts.filter { it.role == role && it.id !in tried } }.map { it.id }.take(MAX_ALTERNATIVES)
    }

    private companion object {
        const val MAX_ALTERNATIVES = 3
        val exemptionRules =
            setOf(
                ScreenRule.EXEMPTION_REVIEW_MISSING,
                ScreenRule.EXEMPTION_RATIO_EXCEEDED,
                ScreenRule.EXEMPTION_REPEATED,
            )
    }
}

internal class KitCauses(
    private val ops: List<KitOp>,
) {
    fun locate(findings: List<Finding>): List<LocatedFinding> = findings.map { LocatedFinding(it, cause(it)) }

    // 발행 조건은 이번에 고치지 않은 부품에도 걸리므로, 고친 연산이 없으면 발행이 원인이다.
    private fun cause(finding: Finding): Int? {
        val touching = ops.indices.filter { nameOf(ops[it]) == finding.target.firstOrNull() }
        if (finding.target.isNotEmpty() && touching.isNotEmpty()) return touching.singleOrNull()
        return ops.indexOf(KitOp.Publish).takeIf { it >= 0 }
    }

    private fun nameOf(op: KitOp): String? =
        when (val change = (op as? KitOp.Change)?.change) {
            is KitChange.PutToken -> change.token.name
            is KitChange.RemoveToken -> change.name
            is KitChange.PutPart -> change.part.id.value
            is KitChange.RemovePart -> change.id.value
            null -> null
        }
}

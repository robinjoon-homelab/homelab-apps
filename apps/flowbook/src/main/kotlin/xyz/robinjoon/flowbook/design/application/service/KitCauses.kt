package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.KitOp
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.kit.KitChange

/** 디자인 시스템의 거절이 어느 연산 때문인지 찾는다. */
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

package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.KitOp
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.Rule
import xyz.robinjoon.flowbook.design.domain.kit.KitChange
import xyz.robinjoon.flowbook.design.domain.kit.LookRule

/** 디자인 시스템의 거절이 어느 연산 때문인지 찾는다. */
internal class KitCauses(
    private val ops: List<KitOp>,
) {
    /** [publishing]은 발행 조건에 걸린 거절인지다. 초안을 고치다 걸렸으면 발행은 원인이 아니다. */
    fun locate(
        findings: List<Finding>,
        publishing: Boolean,
    ): List<LocatedFinding> = findings.map { LocatedFinding(it, cause(it, publishing), alternatives(it)) }

    private fun cause(
        finding: Finding,
        publishing: Boolean,
    ): Int? {
        val named = listOfNotNull(finding.target.firstOrNull(), finding.values.lastOrNull().takeIf { finding.rule in tokenRules })
        val suspects = ops.indices.filter { nameOf(ops[it]) in named }
        return when {
            suspects.isNotEmpty() -> suspects.singleOrNull()

            // 발행 조건은 이번에 고치지 않은 부품에도 걸리므로, 고친 연산이 없으면 발행이 원인이다.
            publishing -> ops.indexOf(KitOp.Publish)

            else -> 0.takeIf { ops.size == 1 }
        }
    }

    private fun alternatives(finding: Finding): List<String> = if (finding.rule == LookRule.FONT_ONLY) listOf("font") else emptyList()

    private fun nameOf(op: KitOp): String? =
        when (val change = (op as? KitOp.Change)?.change) {
            is KitChange.PutToken -> change.token.name
            is KitChange.RemoveToken -> change.name
            is KitChange.PutPart -> change.part.id.value
            is KitChange.RemovePart -> change.id.value
            null -> null
        }

    private companion object {
        /** 부품은 그대로인데 토큰을 지우거나 종류를 바꿔도 걸린다. 값의 마지막이 토큰 이름이다. */
        val tokenRules = setOf<Rule>(LookRule.LOOK_TOKEN_UNKNOWN, LookRule.LOOK_TOKEN_KIND)
    }
}

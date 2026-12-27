package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.hasVisibleText
import xyz.robinjoon.flowbook.design.domain.snapshot

/** 사람이 읽는 설명. 검사에는 쓰지 않는다. */
data class Description(
    val name: String,
    val purpose: String,
)

/** [skips]는 건너뛴 검사와 이유다. 건너뛸 수 없는 규칙을 적거나 이유를 비우면 빈틈이 그대로 남는다. */
data class Node(
    val id: NodeId,
    val kind: NodeKind,
    val description: Description,
    val needs: Set<Role> = emptySet(),
    val skips: Map<GapRule, String> = emptyMap(),
    val transitions: List<Transition> = emptyList(),
) {
    fun leadsTo(outcome: Outcome): Boolean = count(outcome) > 0

    fun count(outcome: Outcome): Int = transitions.count { it.branch.outcome == outcome }

    fun skipped(rule: GapRule): Boolean = rule.skippable && skips[rule]?.hasVisibleText() == true

    fun detached(): Node = copy(needs = needs.snapshot(), skips = skips.snapshot(), transitions = transitions.snapshot())
}

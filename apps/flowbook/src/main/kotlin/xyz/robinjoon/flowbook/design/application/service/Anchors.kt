package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.thread.Anchor
import xyz.robinjoon.flowbook.design.domain.thread.TargetState

/** 댓글을 단 버전의 흐름 [then]과 지금 흐름 [now]를 견준다. */
internal fun Anchor.stateIn(
    then: Flow,
    now: Flow,
): TargetState {
    val before = targetIn(then)
    val after = targetIn(now)
    return when {
        after == null -> TargetState.DELETED
        after == before -> TargetState.SAME
        else -> TargetState.CHANGED
    }
}

/** 이 자리가 [flow]에 있으면 견줄 수 있는 값을, 없으면 null을 준다. 상태의 요소는 화면에서 물려받은 것까지 찾는다. */
internal fun Anchor.targetIn(flow: Flow): Any? {
    // 디자인 시스템의 버전만 올렸으면 화면에 놓은 것은 그대로다.
    if (node == null) return flow.content.copy(kit = null)
    val found = flow.graph.node(node) ?: return null
    val body = flow.drawn(node)
    return if (element == null) found to body else body?.placed()?.firstOrNull { it.id == element }
}

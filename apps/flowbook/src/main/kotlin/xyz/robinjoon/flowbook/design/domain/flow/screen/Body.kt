package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.LimitRule
import xyz.robinjoon.flowbook.design.domain.snapshot

sealed interface Body {
    /** 이 본문이 직접 놓은 요소를 자식까지 모두 펼친 목록. 상태가 화면에서 물려받은 요소는 들어가지 않는다. */
    fun placed(): List<Element>

    /** 넘은 한도. 있으면 다른 일을 하기 전에 거절해야 한다. 나머지 일은 재귀로 하고 요소 수만큼 걸린다. */
    fun excess(): Finding?

    fun detached(): Body

    companion object {
        const val MAX_DEPTH = 64
        const val MAX_ELEMENTS = 1_000
        const val MAX_EDITS = 200
    }
}

data class ScreenBody(
    val elements: List<Element>,
) : Body {
    override fun placed(): List<Element> = elements.flattened()

    override fun excess(): Finding? =
        when {
            elements.tooDeep() -> Finding(ScreenRule.BODY_TOO_DEEP, values = listOf("${Body.MAX_DEPTH}"))
            elements.flattened().size > Body.MAX_ELEMENTS -> Finding(LimitRule.TOO_MANY_ELEMENTS, values = listOf("${Body.MAX_ELEMENTS}"))
            else -> null
        }

    override fun detached(): ScreenBody = copy(elements = elements.map(Element::detached).snapshot())
}

/** 주인 화면의 본문과 다른 점만 담는다. */
data class StateBody(
    val edits: List<Edit>,
) : Body {
    override fun placed(): List<Element> = edits.flatMap { it.elements.flattened() }

    override fun excess(): Finding? =
        if (edits.size > Body.MAX_EDITS) {
            Finding(LimitRule.TOO_MANY_CHANGES, values = listOf("${Body.MAX_EDITS}"))
        } else {
            edits.firstNotNullOfOrNull { ScreenBody(it.elements).excess() }
        }

    override fun detached(): StateBody = copy(edits = edits.map(Edit::detached).snapshot())
}

/** 자식까지 모두 펼친 목록. 바깥 요소가 먼저 나온다. */
private fun List<Element>.flattened(): List<Element> {
    val found = mutableListOf<Element>()
    val waiting = ArrayDeque(this)
    while (waiting.isNotEmpty()) {
        val element = waiting.removeFirst()
        found += element
        if (element is PartUse) waiting.addAll(0, element.slots.values.flatten())
    }
    return found
}

private fun List<Element>.tooDeep(): Boolean {
    var level = this
    repeat(Body.MAX_DEPTH) { level = level.filterIsInstance<PartUse>().flatMap { it.slots.values.flatten() } }
    return level.isNotEmpty()
}

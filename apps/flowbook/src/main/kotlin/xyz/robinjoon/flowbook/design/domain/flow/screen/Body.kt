package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.snapshot

sealed interface Body {
    /** 이 본문이 직접 놓은 요소를 자식까지 모두 펼친 목록. 상태가 화면에서 물려받은 요소는 들어가지 않는다. */
    fun placed(): List<Element>

    fun detached(): Body
}

data class ScreenBody(
    val elements: List<Element>,
) : Body {
    override fun placed(): List<Element> = elements.flattened()

    override fun detached(): ScreenBody = copy(elements = elements.map(Element::detached).snapshot())

    /** 숨긴 요소를 자식까지 뺀, 사용자가 실제로 보는 본문. */
    fun shown(): ScreenBody = ScreenBody(elements.shown())

    private fun List<Element>.shown(): List<Element> =
        filter { it.visible }.map { element ->
            if (element is PartUse) {
                element.copy(
                    slots = element.slots.mapValues { it.value.shown() }.filterValues { it.isNotEmpty() },
                )
            } else {
                element
            }
        }
}

/** 주인 화면의 본문과 다른 점만 담는다. */
data class StateBody(
    val edits: List<Edit>,
) : Body {
    override fun placed(): List<Element> = edits.flatMap { it.elements.flattened() }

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

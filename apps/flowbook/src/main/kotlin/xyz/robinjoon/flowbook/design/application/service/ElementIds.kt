package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId

/** 적지 않은 요소 ID를 `button`, `button-2`처럼 부품 이름으로 만든다. 거절 응답만 보고도 어느 요소인지 알 수 있다. */
internal class ElementIds(
    taken: Set<String>,
) {
    private val taken = taken.toMutableSet()
    private val counts = mutableMapOf<String, Int>()

    fun next(name: String): ElementId {
        while (true) {
            val count = counts.merge(name, 1, Int::plus) ?: 1
            val id = if (count == 1) name else "$name-$count"
            if (taken.add(id)) return ElementId(id)
        }
    }
}

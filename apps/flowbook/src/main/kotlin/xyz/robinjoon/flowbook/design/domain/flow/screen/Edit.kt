package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.snapshot

/** [Edit.Insert]가 기준 요소의 어디에 넣는지. [Into]는 그 자리의 맨 뒤에 넣는다. */
sealed interface Position {
    data object Before : Position

    data object After : Position

    data class Into(
        val slot: String,
    ) : Position
}

/** 상태가 화면 본문과 다른 점 하나. [target]은 화면 본문에 있는 요소다. */
sealed interface Edit {
    val target: ElementId

    /** 상태에서 새로 놓는 요소. */
    val elements: List<Element> get() = emptyList()

    fun detached(): Edit = this

    /** 적은 입력값과 부품 상태만 바꾸고 나머지는 화면 본문의 값을 쓴다. */
    data class Change(
        override val target: ElementId,
        val inputs: Map<String, InputValue>,
        val state: PartState? = null,
    ) : Edit {
        override fun detached(): Edit = copy(inputs = inputs.snapshot())
    }

    data class Hide(
        override val target: ElementId,
    ) : Edit

    data class Show(
        override val target: ElementId,
    ) : Edit

    data class Replace(
        override val target: ElementId,
        override val elements: List<Element>,
    ) : Edit {
        override fun detached(): Edit = copy(elements = elements.map(Element::detached).snapshot())
    }

    data class Insert(
        override val target: ElementId,
        val position: Position,
        override val elements: List<Element>,
    ) : Edit {
        override fun detached(): Edit = copy(elements = elements.map(Element::detached).snapshot())
    }
}

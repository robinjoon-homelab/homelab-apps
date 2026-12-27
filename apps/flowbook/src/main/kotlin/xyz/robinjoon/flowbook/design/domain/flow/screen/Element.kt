package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.snapshot

sealed interface Element {
    val id: ElementId
    val transitions: List<TransitionId>
    val visible: Boolean

    fun withVisible(visible: Boolean): Element

    fun detached(): Element
}

/** 이 요소가 일으키는 이동. 조작하는 부품에 이동이 없으면 [reasonForNone]을 적어야 한다. */
data class Connection(
    val transitions: List<TransitionId> = emptyList(),
    val reasonForNone: String? = null,
)

data class Display(
    val repeated: Boolean = false,
    val visible: Boolean = true,
)

/** 디자인 시스템 부품을 놓은 것. 부품의 색이나 크기를 덮어쓰는 필드는 두지 않는다. */
data class PartUse(
    override val id: ElementId,
    val part: PartId,
    val inputs: Map<String, InputValue> = emptyMap(),
    val slots: Map<String, List<Element>> = emptyMap(),
    val connection: Connection = Connection(),
    val display: Display = Display(),
) : Element {
    override val transitions: List<TransitionId> get() = connection.transitions
    override val visible: Boolean get() = display.visible

    override fun withVisible(visible: Boolean): PartUse = copy(display = display.copy(visible = visible))

    override fun detached(): PartUse =
        copy(
            inputs = inputs.snapshot(),
            slots = slots.mapValues { (_, children) -> children.map(Element::detached).snapshot() }.snapshot(),
            connection = connection.copy(transitions = connection.transitions.snapshot()),
        )
}

enum class PieceKind(
    val fillable: Boolean = false,
) {
    TEXT(fillable = true),
    ICON,
    IMAGE(fillable = true),
    SHAPE,
    VECTOR,
    BOX,
}

/** 직접 그린 조각. [content]에는 글자면 문구, 이미지면 자산, 나머지는 모양을 정하는 값을 적는다. */
data class Piece(
    val kind: PieceKind,
    val content: String = "",
) {
    /** 글자와 이미지는 부품의 입력값으로 바꿔 넣을 수 있는 내용이라 모양을 비교할 때 뺀다. */
    val shape: String get() = if (kind.fillable) kind.name else "${kind.name}:$content"
}

/** 부품으로 표현할 수 없어 직접 그린 예외. */
data class Exemption(
    override val id: ElementId,
    val reason: String,
    val reviewed: List<PartId>,
    val pieces: List<Piece>,
    override val transitions: List<TransitionId> = emptyList(),
    override val visible: Boolean = true,
) : Element {
    /** 조각의 순서만 바꾼 예외는 같은 모양으로 본다. */
    val shape: List<String> get() = pieces.map { it.shape }.sorted()

    override fun withVisible(visible: Boolean): Exemption = copy(visible = visible)

    override fun detached(): Exemption =
        copy(reviewed = reviewed.snapshot(), pieces = pieces.snapshot(), transitions = transitions.snapshot())
}

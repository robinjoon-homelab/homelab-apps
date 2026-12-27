package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.snapshot

sealed interface Element {
    val id: ElementId
    val transitions: List<TransitionId>
    val visible: Boolean
    val pressable: Boolean

    fun withVisible(visible: Boolean): Element

    fun detached(): Element
}

/** 이 요소가 일으키는 이동. 조작하는 부품에 이동이 없으면 [reasonForNone]을 적어야 한다. */
data class Connection(
    val transitions: List<TransitionId> = emptyList(),
    val reasonForNone: String? = null,
)

/** 부품을 어떻게 보일지. [state]는 부품이 갖춘 상태 가운데 하나다. */
data class Display(
    val state: PartState = PartState.DEFAULT,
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
    override val pressable: Boolean get() = display.state.pressable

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
    val content: String,
) {
    /**
     * 같은 모양인지 견줄 때 쓰는 값.
     *
     * 글자와 이미지는 부품의 입력값으로 바꿔 넣을 수 있는 내용이라 뺀다. 좌표 사이의 공백과 쉼표는 모양을 바꾸지 않는다.
     */
    val shape: String get() = if (kind.fillable) kind.name else "${kind.name}:${outline()}"

    private fun outline(): String = content.replace(separators, " ").trim().replace(aroundCommand, "$1")

    private companion object {
        val separators = Regex("[\\s,]+")
        val aroundCommand = Regex(" ?([A-Za-z]) ?")
    }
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
    override val pressable: Boolean get() = true

    /**
     * 되풀이해 그렸는지 견줄 모양들. 하나만 겹쳐도 되풀이한 것이다.
     *
     * 조각을 나누거나 글자를 덧붙여 다른 예외처럼 만들지 못하게 조각마다 견준다. 글자만 있는 예외는 흔해서 통째로 견준다.
     */
    val shapes: Set<String>
        get() {
            val drawn = pieces.filter { it.kind != PieceKind.TEXT }.map { it.shape }
            return drawn.ifEmpty { listOf(pieces.joinToString { it.shape }) }.toSet()
        }

    override fun withVisible(visible: Boolean): Exemption = copy(visible = visible)

    override fun detached(): Exemption =
        copy(reviewed = reviewed.snapshot(), pieces = pieces.snapshot(), transitions = transitions.snapshot())
}

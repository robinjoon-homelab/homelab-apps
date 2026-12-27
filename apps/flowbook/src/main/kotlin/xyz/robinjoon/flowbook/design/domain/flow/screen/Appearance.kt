package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.asSeen

/** 사용자에게 보이는 내용이 있는 요소. [children]에도 그런 요소만 남는다. */
internal class SeenElement(
    val element: Element,
    val layout: Boolean,
    val inputs: Map<String, InputValue>,
    val children: Map<String, List<SeenElement>>,
) {
    fun flattened(): List<SeenElement> = listOf(this) + children.values.flatten().flatMap(SeenElement::flattened)
}

/**
 * 요소에 사용자에게 보이는 내용이 있는지 정하는 하나뿐인 기준.
 *
 * 예외 비율, 빈 본문, 이동 연결, 화면과 같은 상태인지가 모두 이 결과만 본다. 기준이 갈라지면 한쪽에서만 보이는 요소로
 * 규칙을 피할 수 있다.
 */
internal class Appearance(
    private val catalog: PartCatalog?,
) {
    fun of(body: ScreenBody): List<SeenElement> = body.elements.mapNotNull(::seen)

    private fun seen(element: Element): SeenElement? =
        when {
            !element.visible -> null
            element is PartUse -> partUse(element)
            else -> SeenElement(element, layout = false, inputs = emptyMap(), children = emptyMap())
        }

    private fun partUse(use: PartUse): SeenElement? {
        val spec = catalog?.part(use.part)
        val children = use.slots.mapValues { it.value.mapNotNull(::seen) }.filterValues { it.isNotEmpty() }
        val inputs = filled(use, spec)
        val layout = spec?.role == Role.LAYOUT
        val shows = children.isNotEmpty() || (!layout && (spec == null || spec.showsBy(inputs)))
        return if (shows) SeenElement(use, layout, inputs, children) else null
    }

    // 생략한 값은 기본값으로 채우고, 비워 둔 값은 적지 않은 것과 같게 만든다.
    private fun filled(
        use: PartUse,
        spec: PartSpec?,
    ): Map<String, InputValue> {
        if (spec == null) return use.inputs
        return spec.inputs
            .mapNotNull { input -> (use.inputs[input.name] ?: input.default)?.let { input.name to it } }
            .filterNot { (_, value) -> value.blank }
            .toMap()
    }

    // 구분선처럼 채울 것이 없는 부품은 놓기만 해도 보인다.
    private fun PartSpec.showsBy(inputs: Map<String, InputValue>): Boolean {
        val visible = this.inputs.filter { it.type.visible }
        return if (visible.isEmpty() && slots.isEmpty()) true else visible.any { it.name in inputs }
    }
}

/** 두 본문이 사용자에게 똑같아 보이는지 견주려고, 보이지 않는 차이를 뺀 모습. */
internal data class Look(
    val what: Any,
    val inputs: Map<String, InputValue>,
    val state: PartState,
    val repeated: Boolean,
    val slots: Map<String, List<Look>>,
)

// 요소 ID, 이유, 연결, 검토한 부품은 보이지 않는다. 배치 부품은 내용이 아니므로 풀어서 자식만 견준다.
internal fun List<SeenElement>.look(): List<Look> =
    flatMap { seen ->
        val slots = seen.children.mapValues { it.value.look() }
        val repeated = seen.element is PartUse && seen.element.display.repeated
        when (val element = seen.element) {
            is Exemption -> listOf(Look(element.pieces.map(Piece::seen), emptyMap(), PartState.DEFAULT, false, emptyMap()))
            is PartUse if seen.layout && !repeated -> slots.values.flatten()
            is PartUse -> listOf(Look(element.part, seen.inputs.mapValues { it.value.seen() }, element.display.state, repeated, slots))
        }
    }

private fun Piece.seen(): Piece = if (kind == PieceKind.TEXT) copy(content = content.asSeen()) else this

private fun InputValue.seen(): InputValue = if (this is InputValue.Text) InputValue.Text(value.asSeen()) else this

package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.InputValue

/** 본문이 가리키는 이미지 하나. [target]은 거절할 때 알려 줄 자리다. */
data class ImageUse(
    val target: List<String>,
    val asset: String,
)

/** 비워 둔 이미지는 아무것도 가리키지 않는다. */
fun Body.images(): List<ImageUse> {
    val changed = (this as? StateBody)?.edits.orEmpty().filterIsInstance<Edit.Change>()
    return placed().flatMap { element ->
        when (element) {
            is PartUse -> element.inputs.images(element.id)
            is Exemption -> element.pieces.filter { it.kind == PieceKind.IMAGE }.map { ImageUse(listOf(element.id.value), it.content) }
        }
    } + changed.flatMap { it.inputs.images(it.target) }
}

private fun Map<String, InputValue?>.images(element: ElementId): List<ImageUse> =
    mapNotNull { (name, value) ->
        (value as? InputValue.Image)?.takeUnless { it.blank }?.let { ImageUse(listOf(element.value, name), it.asset) }
    }

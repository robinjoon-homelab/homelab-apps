package xyz.robinjoon.flowbook.design.domain.flow.screen

@JvmInline
value class ElementId(
    val value: String,
) {
    override fun toString(): String = value
}

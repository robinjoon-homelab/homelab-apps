package xyz.robinjoon.flowbook.design.domain

@JvmInline
value class PartId(
    val value: String,
) {
    override fun toString(): String = value
}

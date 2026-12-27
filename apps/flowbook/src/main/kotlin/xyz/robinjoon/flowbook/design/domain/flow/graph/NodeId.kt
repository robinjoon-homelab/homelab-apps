package xyz.robinjoon.flowbook.design.domain.flow.graph

@JvmInline
value class NodeId(
    val value: String,
) {
    override fun toString(): String = value
}

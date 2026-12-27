package xyz.robinjoon.flowbook.design.domain.flow

import java.util.UUID

@JvmInline
value class FlowId(
    val value: UUID,
) {
    override fun toString(): String = value.toString()
}

package xyz.robinjoon.flowbook.design.domain

import java.util.UUID

@JvmInline
value class SpaceId(
    val value: UUID,
) {
    override fun toString(): String = value.toString()
}

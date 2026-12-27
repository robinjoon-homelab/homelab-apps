package xyz.robinjoon.flowbook.design.domain.thread

import java.util.UUID

@JvmInline
value class ThreadId(
    val value: UUID,
) {
    override fun toString(): String = value.toString()
}

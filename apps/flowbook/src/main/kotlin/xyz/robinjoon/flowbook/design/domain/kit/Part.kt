package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.snapshot

enum class PartState {
    DEFAULT,
    DISABLED,
    ERROR,
    BUSY,
    SELECTED,
}

data class Usage(
    val whenToUse: String,
    val whenNotToUse: String,
)

data class Part(
    val spec: PartSpec,
    val name: String,
    val usage: Usage,
    val states: Set<PartState>,
) {
    val id: PartId get() = spec.id

    fun detached(): Part = copy(spec = spec.detached(), states = states.snapshot())
}

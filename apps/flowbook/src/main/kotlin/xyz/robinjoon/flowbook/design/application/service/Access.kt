package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.ForbiddenException
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.space.Space
import java.util.UUID

/** 볼 수 없는 것과 없는 것을 똑같이 답한다. */
internal fun Flow?.seenBy(requester: Requester): Flow = this?.takeIf { requester.sees(it.space) } ?: throw NotFoundException("flow")

internal fun Requester.requireEditor() {
    if (!editor) throw ForbiddenException()
}

/** [ref]는 ID나 slug다. */
internal fun SpaceRepository.seenBy(
    requester: Requester,
    ref: String,
): Space {
    val id = runCatching { UUID.fromString(ref) }.getOrNull()
    val space = if (id == null) findBySlug(ref) else find(SpaceId(id))
    return space?.takeIf { requester.sees(it.id) } ?: throw NotFoundException("space")
}

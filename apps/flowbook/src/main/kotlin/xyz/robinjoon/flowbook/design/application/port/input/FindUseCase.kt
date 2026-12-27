package xyz.robinjoon.flowbook.design.application.port.input

import xyz.robinjoon.flowbook.design.application.model.FindRequest
import xyz.robinjoon.flowbook.design.application.model.Listing
import xyz.robinjoon.flowbook.design.application.model.Requester

/** 스페이스와 흐름을 찾는다. 볼 수 없는 스페이스는 없는 것처럼 답한다. */
interface FindUseCase {
    fun find(
        requester: Requester,
        request: FindRequest,
    ): Listing
}

package xyz.robinjoon.flowbook.design.application.port.input

import xyz.robinjoon.flowbook.design.application.model.ReadRequest
import xyz.robinjoon.flowbook.design.application.model.ReadResult
import xyz.robinjoon.flowbook.design.application.model.Requester

/** 흐름이나 디자인 시스템에 여러 가지를 한 번에 묻는다. */
interface ReadUseCase {
    fun read(
        requester: Requester,
        request: ReadRequest,
    ): ReadResult
}

package xyz.robinjoon.flowbook.design.application.port.input

import xyz.robinjoon.flowbook.design.application.model.FlowWrite
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.Requester

/** 흐름 하나를 고친다. 전부 적용하거나 전부 거절한다. */
interface WriteFlowUseCase {
    fun write(
        requester: Requester,
        request: FlowWrite,
    ): Receipt
}

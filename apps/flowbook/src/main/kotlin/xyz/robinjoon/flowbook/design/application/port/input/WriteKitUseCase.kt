package xyz.robinjoon.flowbook.design.application.port.input

import xyz.robinjoon.flowbook.design.application.model.KitWrite
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.Requester

/** 디자인 시스템 초안 하나를 고치고 발행한다. 전부 적용하거나 전부 거절한다. */
interface WriteKitUseCase {
    fun write(
        requester: Requester,
        request: KitWrite,
    ): Receipt
}

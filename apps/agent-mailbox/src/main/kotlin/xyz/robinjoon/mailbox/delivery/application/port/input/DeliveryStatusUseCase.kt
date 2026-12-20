package xyz.robinjoon.mailbox.delivery.application.port.input

import xyz.robinjoon.mailbox.delivery.application.model.DeliveryStatus
import java.util.UUID

interface DeliveryStatusUseCase {
    fun status(
        agent: String,
        id: UUID,
    ): DeliveryStatus
}

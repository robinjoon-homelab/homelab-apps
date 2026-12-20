package xyz.robinjoon.mailbox.delivery.application.port.input

import xyz.robinjoon.mailbox.delivery.application.model.Page
import xyz.robinjoon.mailbox.delivery.application.model.RelayWrite
import xyz.robinjoon.mailbox.delivery.application.model.Reservation

interface RelayUseCase {
    fun relay(
        key: String,
        command: RelayWrite,
    ): Reservation

    fun pending(cursor: java.util.UUID?): Page
}

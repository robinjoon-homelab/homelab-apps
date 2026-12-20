package xyz.robinjoon.mailbox.delivery.application.port.input

import xyz.robinjoon.mailbox.delivery.application.model.Dispatch
import xyz.robinjoon.mailbox.delivery.application.model.Outcome

interface DispatchUseCase {
    fun take(): Dispatch?

    fun settle(
        dispatch: Dispatch,
        outcome: Outcome,
    )

    fun maintain(): List<String>
}

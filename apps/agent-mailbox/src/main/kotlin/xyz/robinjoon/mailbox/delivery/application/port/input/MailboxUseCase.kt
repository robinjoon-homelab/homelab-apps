package xyz.robinjoon.mailbox.delivery.application.port.input

import xyz.robinjoon.mailbox.delivery.application.model.Page
import xyz.robinjoon.mailbox.delivery.application.model.Receipt
import xyz.robinjoon.mailbox.delivery.application.model.Write
import java.util.UUID

interface MailboxUseCase {
    fun write(
        agent: String,
        key: String?,
        command: Write,
    ): Receipt

    fun inbox(
        agent: String,
        cursor: UUID?,
    ): Page

    fun history(
        agent: String,
        channel: String,
        thread: UUID?,
        cursor: UUID?,
    ): Page
}

package xyz.robinjoon.mailbox.delivery.application.port.output

import java.util.UUID

interface SlackCursorStore {
    fun dispatchId(post: UUID): UUID

    fun track(
        scope: String,
        thread: String,
        since: String,
    )

    fun positions(scope: String): Map<String, String>

    fun advance(
        scope: String,
        thread: String,
        until: String,
    )
}

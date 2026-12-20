package xyz.robinjoon.mailbox.delivery.application.port.input

interface SlackInbox {
    fun receive(event: SlackIncoming): Boolean
}

data class SlackIncoming(
    val channel: String,
    val ts: String,
    val threadTs: String,
    val user: String,
    val recipient: String,
    val text: String,
)

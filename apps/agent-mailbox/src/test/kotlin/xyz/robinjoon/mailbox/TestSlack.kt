package xyz.robinjoon.mailbox

import xyz.robinjoon.mailbox.delivery.application.port.output.SlackOutcome
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPort
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPost
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackRoom
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC

class TestSlack : SlackPort {
    var rooms =
        mapOf(
            "C1" to SlackRoom("planning", "기획", setOf("dot", "muse", "pickle", MAC)),
            "C2" to SlackRoom("C2", "제품 개발", setOf("dot", "pickle", MAC)),
            "C3" to SlackRoom("design", "디자인", setOf("muse", MAC)),
        )

    override fun channels() = rooms.values.toList()

    override fun channelId(channel: String) = rooms.entries.singleOrNull { it.value.id == channel }?.key

    override fun userId(agent: String) = if (agent == MAC) "U0" else "U" + agent.uppercase()

    override fun publish(post: SlackPost) = SlackOutcome("UNKNOWN")

    override fun reconcile(post: SlackPost) = SlackOutcome("SENT", "1800000000.000002")
}

package xyz.robinjoon.mailbox.delivery.application.service

import xyz.robinjoon.mailbox.delivery.application.model.Outcome
import xyz.robinjoon.mailbox.delivery.application.port.input.DispatchUseCase
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPort
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPost

class SlackDispatch(
    private val queue: DispatchUseCase,
    private val slack: SlackPort,
) {
    fun runOnce() {
        val dispatch = queue.take() ?: return
        val post = dispatch.post
        val location = checkNotNull(post.delivery.slack)
        if (slack.channelId(post.route.channel) != location.channel || slack.userId(post.author.agent) != location.user) {
            queue.settle(dispatch, Outcome("RETRY", null, 30))
            return
        }
        val outbound =
            SlackPost(post.id, post.author.agent, post.route.channel, location.thread, post.content.text, dispatch.mention)
        val result = if (dispatch.reconcile) slack.reconcile(outbound) else slack.publish(outbound)
        queue.settle(dispatch, Outcome(result.status, result.ts, result.retryAfterSeconds))
    }
}

package xyz.robinjoon.mailbox

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import xyz.robinjoon.mailbox.delivery.application.model.Ack
import xyz.robinjoon.mailbox.delivery.application.model.Claim
import xyz.robinjoon.mailbox.delivery.application.model.Delivered
import xyz.robinjoon.mailbox.delivery.application.model.Finalize
import xyz.robinjoon.mailbox.delivery.application.model.Outcome
import xyz.robinjoon.mailbox.delivery.application.model.Register
import xyz.robinjoon.mailbox.delivery.application.model.Renew
import xyz.robinjoon.mailbox.delivery.application.model.Reply
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.model.Write
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import java.util.UUID
import java.util.concurrent.Executors

class MailboxServiceTest : DeliveryFixture() {
    private var time = now
    private val mailbox get() = Server(time).api
    private var timestamp = 1800000000L

    private fun publish() {
        val queue = Server(time).queue
        val task = queue.take() ?: return
        queue.settle(task, Outcome("SENT", "${timestamp++}.000000", null))
    }

    private fun write(
        agent: String,
        command: Write,
        key: String = UUID.randomUUID().toString(),
    ) = db.inTransaction {
        val receipt = mailbox.write(agent, key, command)
        if (command is Send || command is Reply) publish()
        receipt
    }

    private fun inbox(
        agent: String,
        cursor: UUID? = null,
    ) = db.inTransaction { mailbox.inbox(agent, cursor) }

    private fun thread(
        agent: String,
        id: UUID,
    ) = db.inTransaction { mailbox.thread(agent, id, null) }

    private fun history(
        agent: String,
        channel: String,
    ) = db.inTransaction { mailbox.history(agent, channel, null) }

    @Test
    fun concurrentClaims() {
        val id = write("dot", Send("trial", "planning", "muse")).id
        assertThrows<NoSuchElementException> { write("pickle", Claim(id)) }
        Executors.newFixedThreadPool(8).use { pool ->
            val attempts = List(16) { pool.submit<Boolean> { runCatching { write("muse", Claim(id)) }.isSuccess } }
            assertEquals(1, attempts.count { it.get() })
        }
        assertTrue(inbox("muse").items.isEmpty())
    }

    @Test
    fun renewExpireAndHold() {
        val id = write("muse", Send("trial", "dot-muse", "dot")).id
        val first = requireNotNull(write("dot", Claim(id)).claimToken)
        time = time.plusSeconds(1200)
        val renewed = write("dot", Renew(id, first))
        assertEquals(time.plusSeconds(2700), renewed.expiresAt)
        time = requireNotNull(renewed.expiresAt)
        assertThrows<IllegalStateException> { write("dot", Renew(id, first)) }
        repeat(2) {
            assertEquals(
                id,
                inbox("dot")
                    .items
                    .single()
                    .id,
            )
            val next = write("dot", Claim(id))
            assertNotEquals(first, next.claimToken)
            assertThrows<IllegalStateException> { write("dot", Reply(id, first, "late")) }
            time = requireNotNull(next.expiresAt)
        }
        assertTrue(inbox("dot").items.isEmpty())
        assertThrows<IllegalStateException> { write("dot", Claim(id)) }
        assertTrue(inbox("muse").items.isEmpty())
    }

    @Test
    fun macReplyAndRetries() {
        val grant = direct.copy(channels = listOf("dot-mac"))
        db.inTransaction { mailbox.relay("register", Register(listOf(grant))) }
        val question = Send("trial", "dot-mac", MAC)
        val id = write("dot", question, "send").id
        assertEquals(id, write("dot", question, "send").id)
        assertThrows<IllegalStateException> { write("dot", question.copy(text = "other"), "send") }
        val token = claim(MAC, id)
        assertThrows<IllegalArgumentException> { write(MAC, Send("progress", replyTo = id)) }
        assertTrue(inbox("dot").items.isEmpty())
        db.inTransaction { mailbox.relay("receipt", Delivered(id, token, "local-proof")) }
        val answer = Finalize(id, ref, "answer")
        val receipt = db.inTransaction { mailbox.relay("send", answer) }
        assertEquals(receipt, db.inTransaction { mailbox.relay("send", answer) })
        assertThrows<IllegalStateException> { db.inTransaction { mailbox.relay("extra", answer) } }
        val item = inbox("dot").items.single()
        assertEquals(id, item.replyTo)
        assertEquals(receipt.id, item.id)
        assertEquals("result", item.kind)
        assertEquals(2, thread(MAC, item.id).items.size)
        assertTrue(history("dot", "planning").items.isEmpty())
    }

    private fun claim(
        agent: String,
        id: UUID,
    ) = requireNotNull(write(agent, Claim(id)).claimToken)

    @Test
    fun directConversations() {
        val post = Send("one", "dot-muse")
        val plain = write("dot", post).id
        assertTrue(inbox("muse").items.isEmpty())
        assertThrows<NoSuchElementException> { thread("pickle", plain) }
        assertThrows<NoSuchElementException> { history("pickle", "dot-muse") }
        assertThrows<NoSuchElementException> { write("pickle", Send("bad", replyTo = plain)) }
        assertThrows<IllegalArgumentException> { write(MAC, post) }
        assertThrows<IllegalArgumentException> { write("dot", post.copy(mention = "pickle")) }
        assertThrows<IllegalArgumentException> { write("dot", post.copy(mention = "dot")) }
        assertThrows<IllegalArgumentException> { write("dot", post.copy(replyTo = plain)) }
        assertEquals(1, history("muse", "dot-muse").items.size)
        assertEquals(1, thread("dot", plain).items.size)
        assertTrue(inbox("pickle").items.isEmpty())
        val id = write("dot", post.copy(mention = "muse")).id
        val token = claim("muse", id)
        assertThrows<IllegalArgumentException> { write("muse", Reply(id, token, "bad", "pickle")) }
        assertTrue(inbox("dot").items.isEmpty())
        val answer = Reply(id, token, "ok")
        write("muse", answer)
        assertThrows<IllegalStateException> { write("muse", answer) }
        write("muse", Send("more", replyTo = id))
        assertEquals(3, thread("dot", id).items.size)
        assertEquals(
            "ok",
            inbox("dot")
                .items
                .single()
                .text,
        )
    }

    @Test
    fun delayedReplyWithMentionMergesNotifications() {
        val id = write("dot", Send("review", "dot-muse", "muse")).id
        write("muse", Ack(id, claim("muse", id)))
        write("muse", Send("again", mention = "dot", replyTo = id))
        assertEquals(
            "request",
            inbox("dot")
                .items
                .single()
                .kind,
        )
    }

    @Test
    fun independentNotifications() {
        val id = write("dot", Send("start", "planning", "muse")).id
        val reply = Reply(id, claim("muse", id), "review", "pickle")
        val next = write("muse", reply, "review")
        assertEquals(next, write("muse", reply, "review"))
        val result = inbox("dot").items.single()
        val request = inbox("pickle").items.single()
        assertEquals(next.id, result.id)
        assertEquals(next.id, request.id)
        assertEquals("result", result.kind)
        assertEquals("request", request.kind)
        val token = claim("dot", next.id)
        assertThrows<IllegalStateException> { write("dot", Reply(next.id, token, "loop")) }
        write("dot", Ack(next.id, token))
        val proof = claim("pickle", next.id)
        write("pickle", Reply(next.id, proof, "done", "muse"))
        assertEquals(
            "request",
            inbox("muse")
                .items
                .single()
                .kind,
        )
        assertEquals(3, thread("dot", next.id).items.size)
        assertTrue(inbox("dot").items.isEmpty())
    }

    @Test
    fun agentsCanKeepAskingAndEndWithOneResult() {
        val root = write("pickle", Send("질문", "planning", "muse")).id
        var current = root
        repeat(12) { turn ->
            val sender = if (turn % 2 == 0) "muse" else "pickle"
            val other = if (sender == "muse") "pickle" else "muse"
            val item = inbox(sender).items.single()
            assertEquals(current, item.id)
            assertEquals("request", item.kind)
            val reply = Reply(current, claim(sender, current), "후속 질문 $turn", other)
            val next = write(sender, reply, "turn-$turn")
            assertEquals(next, write(sender, reply, "turn-$turn"))
            assertEquals(root, next.threadId)
            current = next.id
        }
        val last = write("muse", Reply(current, claim("muse", current), "결론"))
        val result = inbox("pickle").items.single()
        assertEquals("result", result.kind)
        assertEquals(last.id, result.id)
        write("pickle", Ack(result.id, claim("pickle", result.id)))
        assertTrue(inbox("muse").items.isEmpty())
        assertTrue(inbox("pickle").items.isEmpty())
        assertEquals(14, thread("muse", root).items.size)
    }

    @Test
    fun textAndPageBoundariesSurviveRestart() {
        assertThrows<IllegalArgumentException> { write("dot", Send("x".repeat(4001), "planning", "muse")) }
        val first = write("dot", Send("x".repeat(4000), "planning", "muse"))
        repeat(100) {
            write("dot", Send("$it", "planning"))
        }
        val page = history("muse", "planning")
        assertEquals(100, page.items.size)
        assertEquals(first.id, page.items.first().id)
        val secondPage = db.inTransaction { mailbox.history("muse", "planning", requireNotNull(page.nextCursor)) }
        assertEquals("99", secondPage.items.single().text)
        time = time.plusSeconds(86400)
        assertEquals(first.id, inbox("muse").items.single().id)
    }

    @Test
    fun inboxCursorSurvivesClaimAndMoreThanOneHundredRequests() {
        db.inTransaction {
            val api = mailbox
            val root = api.write("dot", "root", Send("topic", "planning")).id
            publish()
            repeat(104) { index ->
                api.write("dot", "item-$index", Send(index.toString(), mention = "muse", replyTo = root))
                publish()
            }
        }
        val first = inbox("muse")
        assertEquals(100, first.items.size)
        val cursor = requireNotNull(first.nextCursor)
        claim("muse", cursor)
        assertEquals(listOf("100", "101", "102", "103"), inbox("muse", cursor).items.map { it.text })
    }

    @Test
    fun retiredChannelCannotLeakThroughStoredNotifications() {
        val id = write("dot", Send("old", "planning", "muse")).id
        db.inTransaction {
            val server = Server()
            val original = requireNotNull(server.store.post(id))
            server.store.save(original.copy(route = original.route.copy(channel = "retired")))
        }
        assertTrue(inbox("muse").items.isEmpty())
        assertThrows<NoSuchElementException> { claim("muse", id) }
        assertThrows<NoSuchElementException> { thread("muse", id) }
        assertThrows<NoSuchElementException> { write("dot", Send("invalid", "retired")) }
    }
}

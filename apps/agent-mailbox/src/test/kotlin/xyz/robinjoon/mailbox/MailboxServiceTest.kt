package xyz.robinjoon.mailbox

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import xyz.robinjoon.mailbox.delivery.application.model.Ack
import xyz.robinjoon.mailbox.delivery.application.model.Claim
import xyz.robinjoon.mailbox.delivery.application.model.Renew
import xyz.robinjoon.mailbox.delivery.application.model.Reply
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.service.MailboxService
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.Executors

class MailboxServiceTest {
    private var now = Instant.EPOCH
    private val mailbox =
        MailboxService(
            object : Clock() {
                override fun instant() = now

                override fun getZone() = ZoneOffset.UTC

                override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
            },
        )

    @Test
    fun concurrentClaims() {
        val id = mailbox.write("dot", null, Send("trial", "sandbox", "muse")).id
        assertThrows<NoSuchElementException> { mailbox.write("pickle", null, Claim(id)) }
        Executors.newFixedThreadPool(8).use { pool ->
            val attempts = List(16) { pool.submit<Boolean> { runCatching { mailbox.write("muse", null, Claim(id)) }.isSuccess } }
            assertEquals(1, attempts.count { it.get() })
        }
        assertTrue(mailbox.inbox("muse", null).items.isEmpty())
    }

    @Test
    fun renewExpireAndHold() {
        val id = mailbox.write(MAC, null, Send("trial", "dot-mac", "dot")).id
        val first = requireNotNull(mailbox.write("dot", null, Claim(id)).claimToken)
        now = now.plusSeconds(1200)
        val renewed = mailbox.write("dot", null, Renew(id, first))
        assertEquals(now.plusSeconds(2700), renewed.expiresAt)
        now = requireNotNull(renewed.expiresAt)
        assertThrows<IllegalStateException> { mailbox.write("dot", null, Renew(id, first)) }
        repeat(2) {
            assertEquals(
                id,
                mailbox
                    .inbox("dot", null)
                    .items
                    .single()
                    .id,
            )
            val next = mailbox.write("dot", null, Claim(id))
            assertNotEquals(first, next.claimToken)
            assertThrows<IllegalStateException> { mailbox.write("dot", null, Reply(id, first, "late")) }
            now = requireNotNull(next.expiresAt)
        }
        assertTrue(mailbox.inbox("dot", null).items.isEmpty())
        assertThrows<IllegalStateException> { mailbox.write("dot", null, Claim(id)) }
        assertTrue(mailbox.inbox(MAC, null).items.isEmpty())
    }

    @Test
    fun macReplyAndRetries() {
        val question = Send("trial", "dot-mac", MAC)
        val id = mailbox.write("dot", "send", question).id
        assertEquals(id, mailbox.write("dot", "send", question).id)
        assertThrows<IllegalStateException> { mailbox.write("dot", "send", question.copy(text = "other")) }
        val token = requireNotNull(mailbox.write(MAC, null, Claim(id)).claimToken)
        val answer = Send("answer", replyTo = id)
        mailbox.write(MAC, null, Send("progress", replyTo = id))
        assertTrue(mailbox.inbox("dot", null).items.isEmpty())
        mailbox.write(MAC, null, Ack(id, token))
        val receipt = mailbox.write(MAC, "send", answer)
        assertEquals(receipt, mailbox.write(MAC, "send", answer))
        mailbox.write(MAC, null, Send("extra", replyTo = id))
        val item = mailbox.inbox("dot", null).items.single()
        assertEquals(id, item.replyTo)
        assertEquals(receipt.id, item.id)
        assertEquals("result", item.kind)
        assertEquals(4, mailbox.thread(MAC, receipt.id, null).items.size)
        assertTrue(mailbox.history("dot", "sandbox", null).items.isEmpty())
    }

    private fun claim(
        agent: String,
        id: UUID,
    ) = requireNotNull(mailbox.write(agent, null, Claim(id)).claimToken)

    @Test
    fun directConversations() {
        val post = Send("one", "dot-muse")
        val plain = mailbox.write("dot", null, post).id
        assertTrue(mailbox.inbox("muse", null).items.isEmpty())
        assertThrows<NoSuchElementException> { mailbox.thread("pickle", plain, null) }
        assertThrows<NoSuchElementException> { mailbox.history("pickle", "dot-muse", null) }
        assertThrows<NoSuchElementException> { mailbox.write("pickle", null, Send("bad", replyTo = plain)) }
        assertThrows<NoSuchElementException> { mailbox.write(MAC, null, post) }
        assertThrows<IllegalArgumentException> { mailbox.write("dot", null, post.copy(mention = "pickle")) }
        assertThrows<IllegalArgumentException> { mailbox.write("dot", null, post.copy(mention = "dot")) }
        assertThrows<IllegalArgumentException> { mailbox.write("dot", null, post.copy(replyTo = plain)) }
        assertEquals(1, mailbox.history("muse", "dot-muse", null).items.size)
        assertEquals(1, mailbox.thread("dot", plain, null).items.size)
        assertTrue(mailbox.inbox("pickle", null).items.isEmpty())
        val id = mailbox.write("dot", null, post.copy(mention = "muse")).id
        val token = claim("muse", id)
        assertThrows<IllegalArgumentException> { mailbox.write("muse", null, Reply(id, token, "bad", "pickle")) }
        assertTrue(mailbox.inbox("dot", null).items.isEmpty())
        val answer = Reply(id, token, "ok")
        mailbox.write("muse", null, answer)
        assertThrows<IllegalStateException> { mailbox.write("muse", null, answer) }
        mailbox.write("muse", null, Send("more", replyTo = id))
        assertEquals(3, mailbox.thread("dot", id, null).items.size)
        assertEquals(
            "ok",
            mailbox
                .inbox("dot", null)
                .items
                .single()
                .text,
        )
    }

    @Test
    fun delayedReplyWithMentionMergesNotifications() {
        val id = mailbox.write("dot", null, Send("review", "dot-muse", "muse")).id
        mailbox.write("muse", null, Ack(id, claim("muse", id)))
        mailbox.write("muse", null, Send("again", mention = "dot", replyTo = id))
        assertEquals(
            "request",
            mailbox
                .inbox("dot", null)
                .items
                .single()
                .kind,
        )
    }

    @Test
    fun independentNotifications() {
        val id = mailbox.write("dot", null, Send("start", "planning", "muse")).id
        val reply = Reply(id, claim("muse", id), "review", "pickle")
        val next = mailbox.write("muse", "review", reply)
        assertEquals(next, mailbox.write("muse", "review", reply))
        val result = mailbox.inbox("dot", null).items.single()
        val request = mailbox.inbox("pickle", null).items.single()
        assertEquals(next.id, result.id)
        assertEquals(next.id, request.id)
        assertEquals("result", result.kind)
        assertEquals("request", request.kind)
        val token = claim("dot", next.id)
        assertThrows<IllegalStateException> { mailbox.write("dot", null, Reply(next.id, token, "loop")) }
        mailbox.write("dot", null, Ack(next.id, token))
        val proof = claim("pickle", next.id)
        mailbox.write("pickle", null, Reply(next.id, proof, "done", "muse"))
        assertEquals(
            "request",
            mailbox
                .inbox("muse", null)
                .items
                .single()
                .kind,
        )
        assertEquals(3, mailbox.thread("dot", next.id, null).items.size)
        assertTrue(mailbox.inbox("dot", null).items.isEmpty())
    }

    @Test
    fun sharedMentionLimit() {
        val root = mailbox.write("dot", null, Send("start", "sandbox", "muse")).id
        val continuation = Send("more", mention = "pickle", replyTo = root)
        repeat(3) { mailbox.write("dot", null, continuation) }
        val token = claim("muse", root)
        assertThrows<IllegalStateException> { mailbox.write("muse", null, Reply(root, token, "stop", "dot")) }
        assertThrows<IllegalStateException> { mailbox.write("dot", null, continuation) }
        assertTrue(mailbox.inbox("dot", null).items.isEmpty())
        mailbox.write("muse", null, Reply(root, token, "done"))
        assertEquals(
            "result",
            mailbox
                .inbox("dot", null)
                .items
                .single()
                .kind,
        )
        assertEquals(5, mailbox.thread("muse", root, null).items.size)
    }

    @Test
    fun capacityAndReset() {
        assertThrows<IllegalArgumentException> { mailbox.write("dot", null, Send("x".repeat(4001), "dot-mac", MAC)) }
        val first = mailbox.write("dot", "first", Send("x".repeat(4000), "dot-mac", MAC))
        repeat(1023) { mailbox.write("dot", null, Send("$it", "dot-mac", MAC)) }
        val page = mailbox.inbox(MAC, null)
        assertEquals(100, page.items.size)
        assertEquals(
            "99",
            mailbox
                .inbox(MAC, page.nextCursor)
                .items
                .first()
                .text,
        )
        val key = requireNotNull(mailbox.write(MAC, null, Claim(first.id)).claimToken)
        assertThrows<IllegalStateException> { mailbox.write(MAC, null, Reply(first.id, key, "full")) }
        mailbox.write(MAC, null, Ack(first.id, key))
        now = now.plusSeconds(86400)
        assertTrue(mailbox.inbox(MAC, null).items.isEmpty())
        mailbox.write("dot", "first", Send("new", "dot-mac", MAC))
        assertEquals(
            "new",
            mailbox
                .inbox(MAC, null)
                .items
                .single()
                .text,
        )
    }
}

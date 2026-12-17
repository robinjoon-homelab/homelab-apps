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
import xyz.robinjoon.mailbox.delivery.domain.letter.CHANNEL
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
        val id = mailbox.write("dot", null, Send("trial", "muse")).id
        assertThrows<NoSuchElementException> { mailbox.write("pickle", null, Claim(id)) }
        Executors.newFixedThreadPool(8).use { pool ->
            val attempts = List(16) { pool.submit<Boolean> { runCatching { mailbox.write("muse", null, Claim(id)) }.isSuccess } }
            assertEquals(1, attempts.count { it.get() })
        }
        assertTrue(mailbox.inbox("muse", null).items.isEmpty())
    }

    @Test
    fun renewExpireAndHold() {
        val id = mailbox.write(MAC, null, Send("trial", "dot")).id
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
        val question = Send("trial", MAC)
        val id = mailbox.write("dot", "send", question).id
        assertEquals(id, mailbox.write("dot", "send", question).id)
        assertThrows<IllegalStateException> { mailbox.write("dot", "send", question.copy(text = "other")) }
        val token = requireNotNull(mailbox.write(MAC, null, Claim(id)).claimToken)
        val answer = Send("answer", replyTo = id)
        assertThrows<IllegalStateException> { mailbox.write(MAC, null, answer) }
        mailbox.write(MAC, null, Ack(id, token))
        val receipt = mailbox.write(MAC, "send", answer)
        assertEquals(receipt, mailbox.write(MAC, "send", answer))
        assertThrows<IllegalStateException> { mailbox.write(MAC, null, answer) }
        assertEquals(
            id,
            mailbox
                .inbox("dot", null)
                .items
                .single()
                .replyTo,
        )
        assertTrue(mailbox.history("dot", CHANNEL, null, null).items.isEmpty())
    }

    @Test
    fun slackRouting() {
        val post = Send("trial", channel = CHANNEL, mention = "muse")
        assertThrows<IllegalArgumentException> { mailbox.write("muse", null, post) }
        assertThrows<IllegalArgumentException> { mailbox.write(MAC, null, post) }
        val id = mailbox.write("dot", null, post).id
        val token = requireNotNull(mailbox.write("muse", null, Claim(id)).claimToken)
        val next = mailbox.write("muse", null, Reply(id, token, "try", "pickle", "handoff")).id
        val proof = requireNotNull(mailbox.write("pickle", null, Claim(next)).claimToken)
        mailbox.write("pickle", null, Reply(next, proof, "answer"))
        val returned = mailbox.inbox("muse", null).items.single()
        assertEquals("return", returned.slack?.action)
        val last = requireNotNull(mailbox.write("muse", null, Claim(returned.id)).claimToken)
        mailbox.write("muse", null, Reply(returned.id, last, "done"))
        assertEquals(4, mailbox.history("dot", CHANNEL, id, null).items.size)
        assertTrue(mailbox.inbox("pickle", null).items.isEmpty())
        assertThrows<NoSuchElementException> { mailbox.history("dot", CHANNEL, next, null) }
    }

    @Test
    fun capacityAndReset() {
        assertThrows<IllegalArgumentException> { mailbox.write("dot", null, Send("x".repeat(4001), MAC)) }
        val first = mailbox.write("dot", "first", Send("x".repeat(4000), MAC))
        repeat(1023) { mailbox.write("dot", null, Send("$it", MAC)) }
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
        mailbox.write("dot", "first", Send("new", MAC))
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

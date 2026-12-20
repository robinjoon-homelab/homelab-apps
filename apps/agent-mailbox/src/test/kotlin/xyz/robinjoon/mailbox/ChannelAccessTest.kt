package xyz.robinjoon.mailbox

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import xyz.robinjoon.mailbox.delivery.application.model.Claim
import xyz.robinjoon.mailbox.delivery.application.model.Outcome
import xyz.robinjoon.mailbox.delivery.application.model.Publication
import xyz.robinjoon.mailbox.delivery.application.model.Published
import xyz.robinjoon.mailbox.delivery.application.model.Register
import xyz.robinjoon.mailbox.delivery.application.model.Reply
import xyz.robinjoon.mailbox.delivery.application.model.Reserve
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.model.Session
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackIncoming
import xyz.robinjoon.mailbox.delivery.application.service.DeliveryStatusService
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import java.util.UUID

class ChannelAccessTest : DeliveryFixture() {
    private val original = slack.rooms
    private val development = original.getValue("C2")
    private val server = Server()
    private val api = server.api
    private val status = DeliveryStatusService(server.store, server.rooms, server.clock)
    private val work = Session("orca-${UUID.randomUUID()}", "개발", listOf("C2"), mapOf("C2" to "T1:C2:U0"))

    private fun changeMembers(vararg members: String) {
        slack.rooms = original + ("C2" to development.copy(members = members.toSet()))
    }

    private fun publish(
        channel: String,
        mention: String? = null,
    ): UUID =
        db.inTransaction {
            val receipt = api.write("dot", "send", Send("draft", channel, mention))
            val task = requireNotNull(server.queue.take())
            server.queue.settle(task, Outcome("SENT", first, null))
            receipt.id
        }

    @Test
    fun channelNamesAndCandidatesFollowEachSender() {
        db.inTransaction {
            val rooms = api.channels("muse").filter { it.visibility == "group" }
            assertEquals(listOf("planning", "design"), rooms.map { it.id })
            assertEquals("디자인", rooms.last().name)
            assertTrue(rooms.last().mentionCandidates.isEmpty())
            assertEquals(listOf("pickle"), api.channels("dot").single { it.id == "C2" }.mentionCandidates)
            assertTrue(api.channels(MAC).isEmpty())
        }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write("muse", "bad", Send("bad", "C2")) } }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.write("dot", "bad", Send("bad", "C2", "muse")) } }
        val id = publish("C2")
        db.inTransaction {
            assertTrue(api.inbox("pickle", null).items.isEmpty())
            assertEquals(
                id,
                api
                    .history("pickle", "C2", null)
                    .items
                    .single()
                    .id,
            )
        }
        assertThrows<NoSuchElementException> { db.inTransaction { api.history("muse", "C2", null) } }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write("muse", "next", Send("bad", replyTo = id)) } }
        assertThrows<NoSuchElementException> { db.inTransaction { api.thread("muse", id, null) } }
    }

    @Test
    fun membershipLossBlocksReadingClaimingAndReplaying() {
        val id = publish("C2", "pickle")
        val key = db.inTransaction { requireNotNull(api.write("pickle", "claim", Claim(id)).claimToken) }
        changeMembers("dot")
        assertThrows<NoSuchElementException> { db.inTransaction { api.write("pickle", "claim", Claim(id)) } }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write("pickle", "reply", Reply(id, key, "answer")) } }
        assertThrows<NoSuchElementException> { db.inTransaction { api.thread("pickle", id, null) } }
        changeMembers("pickle")
        assertThrows<NoSuchElementException> { db.inTransaction { status.status("dot", id) } }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write("dot", "send", Send("draft", "C2", "pickle")) } }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write("pickle", "reply", Reply(id, key, "answer")) } }
        slack.rooms = original
        db.inTransaction {
            val reply = api.write("pickle", "reply", Reply(id, key, "answer"))
            assertEquals(id, reply.threadId)
            val task = requireNotNull(server.queue.take())
            assertEquals(
                "C2",
                task.post.delivery.slack
                    ?.channel,
            )
            assertEquals(
                first,
                task.post.delivery.slack
                    ?.thread,
            )
        }
    }

    @Test
    fun aliasReassignmentDoesNotMoveHistoryOrPosts() {
        val id = publish("planning", "muse")
        val next = db.inTransaction { api.write("dot", "next", Send("follow", replyTo = id)) }
        slack.rooms = original - "C1" + ("C9" to original.getValue("C1"))
        db.inTransaction {
            assertTrue(api.inbox("muse", null).items.isEmpty())
            assertTrue(api.history("dot", "planning", null).items.isEmpty())
            assertNull(server.queue.take())
            assertEquals(
                Publication.HELD,
                server.store
                    .post(next.id)
                    ?.delivery
                    ?.status,
            )
        }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write("dot", "bad", Send("wrong", replyTo = id)) } }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write("muse", "claim", Claim(id)) } }
        slack.rooms = original
        assertEquals(
            id,
            db.inTransaction {
                api
                    .inbox("muse", null)
                    .items
                    .single()
                    .id
            },
        )
    }

    @Test
    fun temporaryDiscoveryFailureKeepsPublicationAndReconciliationSeparate() {
        val id = db.inTransaction { api.write("dot", "send", Send("text", "C2", "pickle")).id }
        slack.rooms = emptyMap()
        db.inTransaction {
            assertNull(server.queue.take())
            assertEquals(
                Publication.QUEUED,
                server.store
                    .post(id)
                    ?.delivery
                    ?.status,
            )
            assertTrue(api.channels("dot").all { it.visibility == "direct" })
            api.write("dot", "local", Send("local", "dot-muse", "muse"))
            assertEquals(
                "local",
                api
                    .inbox("muse", null)
                    .items
                    .single()
                    .text,
            )
        }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write("dot", "no-room", Send("x", "C2")) } }
        slack.rooms = original
        db.inTransaction {
            val restored = Server(now.plusSeconds(30))
            val task = requireNotNull(restored.queue.take())
            assertFalse(task.reconcile)
            restored.queue.settle(task, Outcome("UNKNOWN", null, 1))
            changeMembers("dot")
            assertNull(Server(now.plusSeconds(31)).queue.take())
            slack.rooms = original
            val job = requireNotNull(Server(now.plusSeconds(61)).queue.take())
            assertTrue(job.reconcile)
            assertEquals(id, job.post.id)
        }
    }

    @Test
    fun relayRequiresMembershipChannelPermissionAndMatchingGrant() {
        val excluded = Session("orca-${UUID.randomUUID()}", "디자인", listOf("design"), mapOf("design" to "T1:C3:U0"))
        val id = publish("C2")
        assertThrows<NoSuchElementException> { db.inTransaction { api.history(MAC, "C2", null) } }
        db.inTransaction {
            api.relay("register", Register(listOf(session, work, excluded)))
            assertEquals(setOf("planning", "C2"), api.channels(MAC).map { it.id }.toSet())
            assertEquals(
                id,
                api
                    .thread(MAC, id, null)
                    .items
                    .single()
                    .id,
            )
            val room = api.channels("dot").single { it.id == "C2" }
            assertEquals(mapOf(work.ref to "개발"), room.sessionTitles)
            assertEquals(listOf("pickle", work.ref), room.mentionCandidates)
        }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.relay("mismatch", Reserve(ref, "C2", "bad")) } }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.relay("excluded", Reserve(excluded.ref, "design", "bad")) } }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.relay("target", Reserve(work.ref, "C2", "bad", "muse")) } }
        changeMembers("dot", "pickle")
        db.inTransaction {
            assertEquals(listOf("planning"), api.channels(MAC).map { it.id })
            assertTrue(
                api
                    .channels("dot")
                    .single { it.id == "C2" }
                    .sessionTitles
                    .isEmpty(),
            )
        }
        assertThrows<NoSuchElementException> { db.inTransaction { api.thread(MAC, id, null) } }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.write("dot", "session", Send("bad", "C2", work.ref)) } }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.relay("send", Reserve(work.ref, "C2", "bad")) } }
    }

    @Test
    fun staleMacBindingStaysInactiveWithoutBlockingOtherGrants() {
        slack.rooms = original - "C1" + ("C9" to original.getValue("C1"))
        val local = direct.copy(ref = "orca-${UUID.randomUUID()}")
        db.inTransaction {
            api.relay("sync", Register(listOf(session, work, local)))
            val rooms = api.channels(MAC).map { it.id }.toSet()
            assertEquals(setOf("C2", "pickle-mac"), rooms)
            assertTrue(
                api
                    .channels("dot")
                    .single { it.id == "planning" }
                    .sessionTitles
                    .isEmpty(),
            )
            val reserved = api.relay("send", Reserve(work.ref, "C2", "allowed", "dot"))
            assertEquals("C2", reserved.slackChannel)
            api.relay("posted", Published(requireNotNull(reserved.id), first, "C2"))
            assertEquals(
                "allowed",
                api
                    .inbox("dot", null)
                    .items
                    .single()
                    .text,
            )
        }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.relay("bad", Reserve(ref, "planning", "bad")) } }
        slack.rooms = emptyMap()
        db.inTransaction {
            api.relay("replace", Register(listOf(session, local)))
            slack.rooms = original
            assertEquals(setOf("planning", "pickle-mac"), api.channels(MAC).map { it.id }.toSet())
        }
        assertThrows<IllegalStateException> { db.inTransaction { api.relay("send", Reserve(work.ref, "C2", "allowed", "dot")) } }
    }

    @Test
    fun oldSharedRegistrationCannotAuthorizeAndIncomingRequiresRecipientMembership() {
        db.inTransaction {
            server.store.register(listOf(session.copy(bindings = emptyMap())))
            assertTrue(api.channels(MAC).isEmpty())
            val event = SlackIncoming("C2", first, first, "U1", "muse", "question")
            assertFalse(api.receive(event))
            assertTrue(api.receive(event.copy(recipient = "dot")))
            assertEquals(
                "C2",
                api
                    .inbox("dot", null)
                    .items
                    .single()
                    .channel,
            )
        }
    }
}

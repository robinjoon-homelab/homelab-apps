package xyz.robinjoon.mailbox

import homelab.testing.postgres.MigratedPostgresDatabase
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import xyz.robinjoon.mailbox.delivery.adapter.outbound.persistence.PostgresMailboxStore
import xyz.robinjoon.mailbox.delivery.application.model.Ack
import xyz.robinjoon.mailbox.delivery.application.model.Claim
import xyz.robinjoon.mailbox.delivery.application.model.Delivered
import xyz.robinjoon.mailbox.delivery.application.model.Finalize
import xyz.robinjoon.mailbox.delivery.application.model.Outcome
import xyz.robinjoon.mailbox.delivery.application.model.Publication
import xyz.robinjoon.mailbox.delivery.application.model.Published
import xyz.robinjoon.mailbox.delivery.application.model.Register
import xyz.robinjoon.mailbox.delivery.application.model.Reply
import xyz.robinjoon.mailbox.delivery.application.model.Reserve
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.model.Session
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackIncoming
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackOutcome
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPort
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPost
import xyz.robinjoon.mailbox.delivery.application.service.DispatchService
import xyz.robinjoon.mailbox.delivery.application.service.MailboxChannels
import xyz.robinjoon.mailbox.delivery.application.service.MailboxService
import xyz.robinjoon.mailbox.delivery.application.service.MailboxSettings
import xyz.robinjoon.mailbox.delivery.application.service.MessageDelivery
import xyz.robinjoon.mailbox.delivery.application.service.SlackDispatch
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.Executors

abstract class DeliveryFixture {
    protected val db = MigratedPostgresDatabase()
    protected val now = Instant.parse("2026-12-20T12:00:00Z")
    protected val first = "1800000000.000001"
    protected val second = "1800000000.000002"
    protected val ref = "orca-${UUID.randomUUID()}"
    protected val session = Session(ref, "작업", listOf("planning"))
    protected val direct = Session(ref, "비공개", listOf("pickle-mac"))
    private val settings = MailboxSettings("T1", setOf("planning"), setOf("dot", "muse", "pickle"), setOf("U1"))
    protected open val connected = true
    protected val slack =
        object : SlackPort {
            override fun channelId(channel: String) = if (connected && channel == "planning") "C1" else null

            override fun userId(agent: String) = "U" + agent.uppercase()

            override fun publish(post: SlackPost) = SlackOutcome("UNKNOWN")

            override fun reconcile(post: SlackPost) = SlackOutcome("SENT", second)
        }

    protected inner class Server(
        time: Instant = now,
    ) {
        val store = PostgresMailboxStore()
        val clock = Clock.fixed(time, ZoneOffset.UTC)
        val rooms = MailboxChannels(store, slack, settings)
        val delivery = MessageDelivery(store, rooms, clock)
        val api = MailboxService(store, rooms, delivery, clock)
        val queue = DispatchService(store, rooms, delivery, clock)
    }

    @AfterEach
    fun close() = db.close()
}

class DeliveryTest : DeliveryFixture() {
    @Test
    fun restartAndConcurrentClaims() {
        val question = Send("test", "dot-muse", "muse")
        val sent = db.inTransaction { Server().api.write("dot", "1", question) }
        val server = Server()
        assertEquals(sent, db.inTransaction { server.api.write("dot", "1", question) })
        assertThrows<IllegalStateException> { db.inTransaction { server.api.write("dot", "1", question.copy(text = "bad")) } }
        Executors.newFixedThreadPool(4).use { pool ->
            val attempts =
                List(8) { n ->
                    pool.submit<Boolean> {
                        try {
                            db.inTransaction { server.api.write("muse", "claim$n", Claim(sent.id)) }
                            true
                        } catch (conflict: IllegalStateException) {
                            assertNotNull(conflict.message)
                            false
                        }
                    }
                }
            assertEquals(1, attempts.count { it.get() })
        }
        assertTrue(
            db.inTransaction {
                Server()
                    .api
                    .inbox("muse", null)
                    .items
                    .isEmpty()
            },
        )
        assertEquals(
            sent.id,
            db.inTransaction {
                Server(now.plusSeconds(2700))
                    .api
                    .inbox("muse", null)
                    .items
                    .single()
                    .id
            },
        )
    }

    @Test
    fun slackEventReplyAndUncertainPost() {
        val event = SlackIncoming("planning", first, first, "U1", "muse", "question")
        val server = Server()
        db.inTransaction {
            assertTrue(server.api.receive(event))
            assertTrue(server.api.receive(event))
            val id =
                server.api
                    .inbox("muse", null)
                    .items
                    .single()
                    .id
            val key = requireNotNull(server.api.write("muse", "claim", Claim(id)).claimToken)
            val reply = Reply(id, key, "test", "dot")
            val saved = server.api.write("muse", "answer", reply)
            assertEquals(saved, server.api.write("muse", "answer", reply))
            assertTrue(
                server.api
                    .inbox("dot", null)
                    .items
                    .isEmpty(),
            )
            assertEquals(
                1,
                server.api
                    .thread("dot", id, null)
                    .items.size,
            )
        }
        db.inTransaction { SlackDispatch(server.queue, slack).runOnce() }
        val next = Server(now.plusSeconds(31))
        db.inTransaction {
            val task = requireNotNull(next.queue.take())
            assertTrue(task.reconcile)
            assertEquals(
                first,
                task.post.delivery.slack
                    ?.thread,
            )
            assertEquals("dot", task.mention)
            next.queue.settle(task, Outcome("SENT", second, null))
            val item =
                next.api
                    .inbox("dot", null)
                    .items
                    .single()
            assertEquals("test", item.text)
            assertEquals(
                2,
                next.api
                    .thread("dot", item.id, null)
                    .items.size,
            )
            assertNull(next.queue.take())
        }
    }

    @Test
    fun retryThenHold() {
        db.inTransaction {
            val server = Server()
            val sent = server.api.write("dot", "send", Send("text", "planning", "pickle"))
            val job = requireNotNull(server.queue.take())
            server.queue.settle(job, Outcome("RETRY", null, 90))
            assertNull(Server(now.plusSeconds(89)).queue.take())
            val next = Server(now.plusSeconds(90))
            val retry = requireNotNull(next.queue.take())
            assertEquals(sent.id, retry.post.id)
            next.queue.settle(retry, Outcome("HELD", null, null))
            assertEquals(
                Publication.HELD,
                next.store
                    .post(sent.id)
                    ?.delivery
                    ?.status,
            )
            assertTrue(
                next.api
                    .inbox("pickle", null)
                    .items
                    .isEmpty(),
            )
            assertNull(Server(now.plusSeconds(900)).queue.take())
        }
    }

    @Test
    fun independentPostsShareDailyLimit() {
        db.inTransaction {
            val api = Server().api
            repeat(5) {
                api.write("dot", "q$it", Send("q", "dot-muse", "muse"))
                api.write("muse", "a$it", Send("a", "planning", "dot"))
            }
        }
        assertThrows<IllegalStateException> {
            db.inTransaction { Server().api.write("dot", "11", Send("extra", "planning", "muse")) }
        }
        val tomorrow = Server(Instant.parse("2026-12-20T15:00:00Z"))
        db.inTransaction {
            tomorrow.api.write("dot", "11", Send("extra", "dot-muse", "muse"))
            assertEquals(
                6,
                tomorrow.api
                    .inbox("muse", null)
                    .items.size,
            )
        }
    }
}

class RelayTest : DeliveryFixture() {
    @Test
    fun relayDeliveryAndFinalization() {
        val server = Server()
        val api = server.api
        val id =
            db.inTransaction {
                api.relay("sync", Register(listOf(session)))
                val planning = api.channels("dot").single { it.id == "planning" }
                assertEquals("작업", planning.sessionTitles[ref])
                assertTrue(api.channels("dot").none { it.id != "planning" && ref in it.mentionCandidates })
                val sent = api.write("dot", "send", Send("test", "planning", ref))
                assertTrue(api.inbox(MAC, null).items.isEmpty())
                val task = requireNotNull(server.queue.take())
                assertEquals(MAC, task.mention)
                server.queue.settle(task, Outcome("SENT", first, null))
                sent.id
            }
        val proof =
            db.inTransaction {
                val item = api.inbox(MAC, null).items.single()
                assertEquals(first, item.slackTs)
                assertEquals("UDOT", item.slackUser)
                assertEquals(ref, item.sessionRef)
                assertEquals("C1", item.slackChannel)
                requireNotNull(api.write(MAC, "claim", Claim(id)).claimToken)
            }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.write(MAC, "ack", Ack(id, proof)) } }
        val final =
            db.inTransaction {
                api.relay("receipt", Delivered(id, proof, "receipt"))
                assertEquals(
                    id,
                    api
                        .pending(null)
                        .items
                        .single()
                        .id,
                )
                api.relay("answer", Finalize(id, ref, "<&>"))
            }
        assertEquals("&lt;&amp;&gt;", final.text)
        assertEquals(first, final.slackThreadTs)
        assertThrows<IllegalStateException> { db.inTransaction { api.relay("other", Finalize(id, ref, "change")) } }
        db.inTransaction {
            assertTrue(api.inbox("dot", null).items.isEmpty())
            api.relay("published", Published(requireNotNull(final.id), second, "C1"))
            val result = api.inbox("dot", null).items.single()
            assertEquals("result", result.kind)
            assertEquals(id, result.replyTo)
            assertNull(result.sessionRef)
            assertNull(server.queue.take())
        }
    }

    @Test
    fun sessionRevocationAndInterruptedDispatch() {
        val api = Server().api
        val sent =
            db.inTransaction {
                api.relay("sync", Register(listOf(session)))
                api.write("muse", "send", Send("test", "planning", ref))
            }
        db.inTransaction { api.relay("pause", Register(emptyList())) }
        db.inTransaction {
            val server = Server()
            assertNull(server.queue.take())
            assertEquals(
                Publication.HELD,
                server.store
                    .post(sent.id)
                    ?.delivery
                    ?.status,
            )
            assertTrue(api.inbox(MAC, null).items.isEmpty())
        }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.write("dot", "bad", Send("bad", "planning", ref)) } }
        db.inTransaction {
            api.write("dot", "write", Send("normal", "planning"))
            assertNotNull(Server().queue.take())
        }
        db.inTransaction {
            val job = requireNotNull(Server(now.plusSeconds(121)).queue.take())
            assertTrue(job.reconcile)
        }
    }

    @Test
    fun relayOriginAndResultNotification() {
        val server = Server()
        db.inTransaction {
            val api = server.api
            api.relay("sync", Register(listOf(session)))
            val reservation = api.relay("reserve", Reserve(ref, "planning", "hello", "muse"))
            assertEquals("<@UMUSE> hello", reservation.text)
            assertNull(server.queue.take())
            val id = requireNotNull(reservation.id)
            api.relay("published", Published(id, first, "C1"))
            val key = requireNotNull(api.write("muse", "claim", Claim(id)).claimToken)
            api.write("muse", "answer", Reply(id, key, "answer"))
            val job = requireNotNull(server.queue.take())
            assertEquals(MAC, job.mention)
            server.queue.settle(job, Outcome("SENT", second, null))
            val item = api.inbox(MAC, null).items.single()
            assertEquals("result", item.kind)
            assertEquals(ref, item.sessionRef)
            assertEquals(id, item.replyTo)
        }
    }

    @Test
    fun twoSessionsReceiveSeparateItemsForOnePost() {
        val other = session.copy(ref = "orca-${UUID.randomUUID()}", title = "다른 작업")
        db.inTransaction {
            val server = Server()
            val api = server.api
            api.relay("sync", Register(listOf(session, other)))
            val id = requireNotNull(api.relay("send", Reserve(ref, "planning", "review", "muse")).id)
            api.relay("posted", Published(id, first, "C1"))
            val key = requireNotNull(api.write("muse", "claim", Claim(id)).claimToken)
            api.write("muse", "reply", Reply(id, key, "next", other.ref))
            val job = requireNotNull(server.queue.take())
            assertEquals(MAC, job.mention)
            server.queue.settle(job, Outcome("SENT", second, null))
            val items = api.inbox(MAC, null).items
            assertEquals(2, items.map { it.id }.distinct().size)
            assertEquals(ref, items.single { it.kind == "result" }.sessionRef)
            assertEquals(other.ref, items.single { it.kind == "request" }.sessionRef)
            assertEquals(setOf(second), items.map { it.slackTs }.toSet())
        }
    }

    @Test
    fun directRelayDeliveryCannotPublishOrLeakCredentials() {
        db.inTransaction {
            val server = Server()
            val api = server.api
            api.relay("sync", Register(listOf(direct)))
            val question = api.write("pickle", "q", Send("local", "pickle-mac", MAC))
            assertEquals(
                ref,
                api
                    .inbox(MAC, null)
                    .items
                    .single()
                    .sessionRef,
            )
            val key = requireNotNull(api.write(MAC, "claim", Claim(question.id)).claimToken)
            api.relay("delivered", Delivered(question.id, key, "receipt"))
            val afterWeek = Server(now.plusSeconds(8L * 86400))
            afterWeek.queue.maintain()
            assertEquals(
                ref,
                afterWeek.api
                    .pending(null)
                    .items
                    .single()
                    .sessionRef,
            )
            val response = afterWeek.api.relay("answer", Finalize(question.id, ref, "delayed"))
            assertNull(response.slackChannel)
            assertTrue(
                afterWeek.api
                    .pending(null)
                    .items
                    .isEmpty(),
            )
            val day15 = Server(now.plusSeconds(15L * 86400))
            day15.queue.maintain()
            assertNull(day15.store.post(question.id))
            assertEquals(
                "delayed",
                day15.api
                    .inbox("pickle", null)
                    .items
                    .single()
                    .text,
            )
            assertNull(server.queue.take())
        }
        assertThrows<IllegalArgumentException> {
            db.inTransaction { Server().api.write("dot", "block", Send("orca_session_id:example", "planning")) }
        }
        assertTrue(
            db.inTransaction {
                Server()
                    .api
                    .history("dot", "planning", null)
                    .items
                    .isEmpty()
            },
        )
    }

    @Test
    fun directGrantMustBeUniqueAndCannotRetargetPendingWork() {
        val api = Server().api
        val other = direct.copy(ref = "orca-${UUID.randomUUID()}")
        val question = Send("private", "pickle-mac", MAC)
        assertThrows<IllegalArgumentException> { db.inTransaction { api.write("pickle", "send", question) } }
        db.inTransaction { api.relay("ambiguous", Register(listOf(direct, other))) }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.write("pickle", "send", question) } }
        val id =
            db.inTransaction {
                api.relay("sync", Register(listOf(direct)))
                api.write("pickle", "send", question).id
            }
        val unauthorized = Reserve(other.ref, "pickle-mac", "other", "pickle")
        assertThrows<IllegalArgumentException> { db.inTransaction { api.relay("out", unauthorized) } }
        db.inTransaction {
            api.relay("replace", Register(listOf(other)))
            assertTrue(api.inbox(MAC, null).items.isEmpty())
            assertTrue(api.history(MAC, "pickle-mac", null).items.isEmpty())
        }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write(MAC, "claim", Claim(id)) } }
        assertThrows<NoSuchElementException> { db.inTransaction { api.thread(MAC, id, null) } }
        val token =
            db.inTransaction {
                api.relay("restore", Register(listOf(direct)))
                requireNotNull(api.write(MAC, "claim", Claim(id)).claimToken)
            }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.write(MAC, "ack", Ack(id, token)) } }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.write(MAC, "reply", Reply(id, token, "wrong")) } }
        db.inTransaction {
            api.relay("proof", Delivered(id, token, "receipt"))
            api.relay("replace-again", Register(listOf(other)))
            assertTrue(api.pending(null).items.isEmpty())
        }
        assertThrows<NoSuchElementException> { db.inTransaction { api.relay("answer", Finalize(id, other.ref, "wrong")) } }
        assertThrows<NoSuchElementException> { db.inTransaction { api.write(MAC, "claim", Claim(id)) } }
        db.inTransaction {
            api.relay("restore-again", Register(listOf(direct)))
            assertEquals(
                id,
                api
                    .pending(null)
                    .items
                    .single()
                    .id,
            )
            val month = Server(now.plusSeconds(30L * 86400))
            month.queue.maintain()
            assertNull(month.store.post(id))
        }
    }
}

class RetentionTest : DeliveryFixture() {
    @Test
    fun retentionAndWarnings() {
        db.inTransaction {
            val server = Server()
            val pending = server.api.write("dot", "pending", Send("delay", "dot-muse", "muse"))
            val completed = server.api.write("dot", "completed", Send("completed", "dot-muse"))
            val delayed = Server(now.plusSeconds(1800))
            assertEquals(1, delayed.queue.maintain().size)
            assertTrue(delayed.queue.maintain().isEmpty())
            val week = Server(now.plusSeconds(7L * 86400))
            week.queue.maintain()
            assertNull(week.store.post(completed.id))
            assertNotNull(week.store.post(pending.id))
            assertEquals(1, Server(now.plusSeconds(29L * 86400)).queue.maintain().size)
            val month = Server(now.plusSeconds(30L * 86400))
            month.queue.maintain()
            assertTrue(
                month.api
                    .inbox("muse", null)
                    .items
                    .isEmpty(),
            )
        }
    }

    @Test
    fun externalReceiptSurvivesPostExpiryAndRestart() {
        val event = SlackIncoming("planning", first, first, "U1", "muse", "private")
        val id =
            db.inTransaction {
                val api = Server().api
                assertTrue(api.receive(event))
                val item = api.inbox("muse", null).items.single()
                val token = requireNotNull(api.write("muse", "claim", Claim(item.id)).claimToken)
                api.write("muse", "ack", Ack(item.id, token))
                item.id
            }
        db.inTransaction {
            val week = Server(now.plusSeconds(7L * 86400))
            week.queue.maintain()
            assertNull(week.store.post(id))
        }
        db.inTransaction {
            val api = Server(now.plusSeconds(90L * 86400)).api
            assertTrue(api.receive(event))
            assertTrue(api.inbox("muse", null).items.isEmpty())
            assertTrue(api.receive(event.copy(ts = second)))
            assertEquals(
                "private",
                api
                    .inbox("muse", null)
                    .items
                    .single()
                    .text,
            )
        }
    }

    @Test
    fun backfillReceiptsForExistingPosts() {
        MigratedPostgresDatabase("2").use { old ->
            val id = UUID.randomUUID()
            old.execute(
                """
                insert into mailbox_post(id,channel,root,created,external_key,body)
                values ('$id','planning','$id',0,'T1:C1:$first','{}')
                """.trimIndent(),
            )
            old.migrate()
            old.execute("delete from mailbox_post")
            old.inTransaction {
                val api = Server().api
                assertTrue(api.receive(SlackIncoming("planning", first, first, "U1", "muse", "replayed")))
                assertTrue(api.inbox("muse", null).items.isEmpty())
            }
        }
    }
}

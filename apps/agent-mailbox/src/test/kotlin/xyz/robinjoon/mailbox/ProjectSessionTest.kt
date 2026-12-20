package xyz.robinjoon.mailbox

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import xyz.robinjoon.mailbox.delivery.application.model.Published
import xyz.robinjoon.mailbox.delivery.application.model.Register
import xyz.robinjoon.mailbox.delivery.application.model.Reserve
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.model.Session
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC

class ProjectSessionTest : DeliveryFixture() {
    private val server = Server()
    private val api = server.api
    private val shared = Session("orca-12345678-1234-4123-8123-123456789abc", "웹 · 검색", listOf("*"), mapOf("*" to "T1:U0"))
    private val expected = "orca-6e429337-8923-587c-b57f-8793ecc4db34"

    @Test
    fun joinAfterDiscoveryAndKeepSeparateChannelReferences() {
        val all = slack.rooms
        slack.rooms = all - "C2"
        val initial =
            db.inTransaction {
                api.relay("s", Register(listOf(shared, direct)))
                assertEquals(setOf("planning", "design", "pickle-mac"), api.channels(MAC).map { it.id }.toSet())
                api
                    .channels("dot")
                    .single { it.id == "planning" }
                    .sessionTitles.keys
                    .single()
            }
        slack.rooms = all
        db.inTransaction {
            val room = api.channels("dot").single { it.id == "C2" }
            assertNull(room.slackChannel)
            assertEquals(mapOf(expected to shared.title), room.sessionTitles)
            assertNotEquals(initial, expected)
            assertEquals("C2", api.channels(MAC).single { it.id == "C2" }.slackChannel)
            assertEquals("C1", api.channels(MAC).single { it.id == "planning" }.slackChannel)
            assertEquals("C2", api.relay("send", Reserve(expected, "C2", "업무")).slackChannel)
        }
        assertThrows<IllegalArgumentException> { db.inTransaction { api.write("dot", "wrong", Send("x", "C2", initial)) } }
        slack.rooms = all + ("C2" to all.getValue("C2").copy(members = setOf("dot", "pickle")))
        db.inTransaction {
            assertTrue(
                api
                    .channels("dot")
                    .single { it.id == "C2" }
                    .sessionTitles
                    .isEmpty(),
            )
            assertEquals(
                initial,
                api
                    .channels("dot")
                    .single { it.id == "planning" }
                    .sessionTitles.keys
                    .single(),
            )
        }
    }

    @Test
    fun migrationKeepsOldPostOnlyAtOriginalDestination() {
        val id =
            db.inTransaction {
                api.relay("old", Register(listOf(session)))
                val reserved = api.relay("reserve", Reserve(ref, "planning", "기존"))
                api.relay("published", Published(requireNotNull(reserved.id), first, "C1"))
                reserved.id
            }
        val converted = shared.copy(bindings = shared.bindings + ("T1:C1:U0" to ref))
        db.inTransaction {
            api.relay("convert", Register(listOf(converted)))
            assertEquals(
                id,
                api
                    .history(MAC, "planning", null)
                    .items
                    .single()
                    .id,
            )
            assertEquals(
                ref,
                api
                    .channels("dot")
                    .single { it.id == "planning" }
                    .sessionTitles.keys
                    .single(),
            )
            slack.rooms = slack.rooms - "C1" + ("C9" to slack.rooms.getValue("C1"))
            assertTrue(api.history(MAC, "planning", null).items.isEmpty())
            assertNotEquals(
                ref,
                api
                    .channels("dot")
                    .single { it.id == "planning" }
                    .sessionTitles.keys
                    .single(),
            )
        }
    }

    @Test
    fun missingOrWrongWorkspaceAndBotDoNotReplaceRegistrations() {
        db.inTransaction { api.relay("register", Register(listOf(shared))) }
        for (binding in listOf("T2:U0", "T1:U8", "")) {
            val other = shared.copy(bindings = mapOf("*" to binding))
            assertThrows<IllegalArgumentException> { db.inTransaction { api.relay("other", Register(listOf(other))) } }
        }
        db.inTransaction {
            assertEquals(
                expected,
                api
                    .channels("dot")
                    .single { it.id == "C2" }
                    .sessionTitles.keys
                    .single(),
            )
        }
    }
}

package xyz.robinjoon.adocs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class CliFailureTest {
    @Test
    fun `neither output format exposes credentials from malformed origins or nested causes`() {
        val secret = "secret-${UUID.randomUUID()}"
        val invalid = assertThrows(CliFailure::class.java) { Host("https://user:$secret@bad host") }

        assertEquals("invalid_input", Json.read(invalid.output(true)).path("code").asString())
        assertTrue(invalid.output(false).contains("invalid_input"))
        assertFalse(invalid.output(true).contains(secret))
        assertFalse(invalid.output(false).contains(secret))
    }

    @Test
    fun `credential fields and diagnostic text stay out of both error formats while conflict evidence survives`() {
        val access = "access-${UUID.randomUUID()}"
        val refresh = "refresh-${UUID.randomUUID()}"
        val response =
            Json.read(
                """{"code":"conflict","fix":"Read the current document","access_token":"$access","refresh_token":"$refresh",
                "detail":"Authorization: Bearer $access","currentVersion":5,"currentDocument":{"title":"Current"},
                "conflicts":[{"blockId":"para01","currentHash":"head"}]}""",
            )

        val failure = CliFailure.fromServer(response, 409)
        val json = Json.read(failure.output(true))
        val plain = failure.output(false)
        assertEquals(409, json.path("status").asInt())
        assertEquals("conflict", json.path("code").asString())
        assertEquals("Read the current document", json.path("fix").asString())
        for (key in listOf("conflicts", "currentDocument", "currentVersion")) {
            assertEquals(response.get(key), json.get(key))
            assertTrue(plain.contains(key))
        }
        for (secret in listOf(access, refresh)) {
            assertFalse(json.toString().contains(secret))
            assertFalse(plain.contains(secret))
        }
    }
}

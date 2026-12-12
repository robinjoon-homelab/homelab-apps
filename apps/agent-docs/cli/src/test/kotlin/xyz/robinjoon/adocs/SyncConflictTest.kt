package xyz.robinjoon.adocs

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tools.jackson.databind.JsonNode
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.time.Duration

class SyncConflictTest {
    private val original = "<!-- b:para01 h:original -->\noriginal\n"
    private val head = "<!-- b:para01 h:current -->\nremote\n"
    private val conflicts = Json.read("""[{"blockId":"para01","currentHash":"current","currentMarkdown":"remote"}]""")

    @Test
    fun `a refused push preserves the edit and exposes evidence before refreshing and pushing from the same path`(
        @TempDir dir: Path,
    ) {
        val file = dir.resolve("draft.md")
        var remote = original
        val sync =
            Sync(dir.resolve("cache"), { _, _ -> page(remote) }) { _, body ->
                val operation = Json.read(body).path("operations").first()
                if (operation.path("ifHash").asString() != "current") {
                    throw CliFailure("conflict", "Read current block", 409, evidence = mapOf("conflicts" to conflicts))
                }
                remote = operation.path("markdown").asString() + "\n"
                Json.read("""{"revision":3}""")
            }
        sync.pull("doc", file)
        val local = original.replace("\noriginal\n", "\nmine\n")
        Files.writeString(file, local)
        remote = head

        val refused = assertThrows(CliFailure::class.java) { sync.push(file) }
        assertEquals(409, refused.status)
        assertEquals("conflict", refused.code)
        assertEquals(conflicts, Json.read(refused.output(true)).get("conflicts"))
        assertTrue(refused.output(false).contains("currentMarkdown"))
        assertEquals(local, Files.readString(file))
        assertThrows(IllegalArgumentException::class.java) { sync.pull("another", file) }
        Files.writeString(file, local + "new local text")
        val refresh = sync.pull("doc", file)
        val backup = Path.of(refresh.getValue("localEdits").toString())
        assertEquals("doc", refresh["documentId"])
        assertEquals(file.toString(), refresh["file"])
        assertEquals(dir, backup.parent)
        assertEquals(local + "new local text", Files.readString(backup))
        assertEquals(head, Files.readString(file))
        val merged = head.replace("remote", "remote and mine")
        Files.writeString(file, merged)
        assertEquals(3, sync.push(file).path("revision").asInt())
        assertEquals(merged, remote)
        assertEquals(merged, Files.readString(file))
        assertEquals(local + "new local text", Files.readString(backup))
        assertTrue(sync.push(file).path("unchanged").asBoolean())
    }

    @Test
    fun `an uncertain push cannot be replaced by a pull or replayed with a new operation id`(
        @TempDir dir: Path,
    ) {
        val file = dir.resolve("draft.md")
        val cache = dir.resolve("cache")
        val local = original.replace("\noriginal\n", "\nmine\n")
        EditServer(original).use { server ->
            val sync = Sync(cache, { _, _ -> page(server.markdown) }, server::post)
            sync.pull("doc", file)
            Files.writeString(file, local)
            assertThrows(IOException::class.java) { sync.push(file) }

            val accepted = requireNotNull(server.accepted)
            val opId = accepted.path("opId").asString("")
            assertTrue(opId.isNotBlank())
            assertEquals(local, server.markdown)
            assertEquals(2, server.revision)
            val pending = Files.newDirectoryStream(cache, "*.pending.json").use { it.single() }
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(pending)))
            val saved = Json.read(Files.readString(pending))
            assertEquals("doc", saved.path("document").asString())
            assertEquals(local, saved.path("edited").asString())
            val submitted = Json.read(saved.path("body").asString())
            assertEquals(opId, submitted.path("opId").asString())
            assertEquals(accepted, submitted)
            assertEquals(
                "original",
                submitted
                    .path("operations")
                    .single()
                    .path("ifHash")
                    .asString(),
            )

            val restarted = Sync(cache, { _, _ -> page(server.markdown) }, server::post)
            assertThrows(IllegalArgumentException::class.java) { restarted.pull("doc", file) }
            assertEquals(local, Files.readString(file))
            val replay = restarted.push(file)
            assertEquals(opId, replay.path("opId").asString())
            assertEquals(2, replay.path("revision").asInt())
            assertEquals(2, server.revision)
            assertEquals(local, server.markdown)
            assertEquals(local, Files.readString(file))
            assertFalse(Files.exists(pending))
            assertTrue(restarted.push(file).path("unchanged").asBoolean())
        }
    }

    @Test
    fun `working edits made after submission survive a successful response`(
        @TempDir dir: Path,
    ) {
        val file = dir.resolve("draft.md")
        val sync =
            Sync(dir.resolve("cache"), { _, _ -> page(original) }) { _, _ ->
                Files.writeString(file, "new input")
                Json.read("""{"revision":2}""")
            }
        sync.pull("doc", file)
        Files.writeString(file, original.replace("\noriginal\n", "\nmine\n"))

        assertEquals("local_changes", assertThrows(CliFailure::class.java) { sync.push(file) }.code)
        assertEquals("new input", Files.readString(file))
        assertEquals("local_changes", assertThrows(CliFailure::class.java) { sync.push(file) }.code)
        assertEquals("new input", Files.readString(file))
    }

    private class EditServer(
        original: String,
    ) : AutoCloseable {
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        private val client =
            HttpClient
                .newBuilder()
                .proxy(HttpClient.Builder.NO_PROXY)
                .version(HttpClient.Version.HTTP_1_1)
                .build()

        @Volatile
        var accepted: JsonNode? = null
            private set

        @Volatile
        var markdown = original
            private set

        @Volatile
        var revision = 1
            private set

        init {
            server.createContext("/api/documents/doc/edits") { exchange -> exchange.use(::accept) }
            server.start()
        }

        fun post(
            document: String,
            body: String,
        ): JsonNode {
            val url = URI("http://127.0.0.1:${server.address.port}/api/documents/${encoded(document)}/edits")
            val request =
                HttpRequest
                    .newBuilder(url)
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            check(response.statusCode() == 200) { "Unexpected edit response: ${response.statusCode()}" }
            return Json.read(response.body())
        }

        private fun accept(exchange: HttpExchange) {
            if (exchange.requestMethod != "POST" || exchange.requestURI.path != "/api/documents/doc/edits") {
                exchange.sendResponseHeaders(404, -1)
                return
            }
            val edit = Json.read(exchange.requestBody.bufferedReader().use { it.readText() })
            if (accepted == null) {
                markdown = edit
                    .path("operations")
                    .single()
                    .path("markdown")
                    .asString() + "\n"
                revision++
                accepted = edit
                // Drop the connection after committing the edit, before sending any response.
                return
            }
            if (edit != accepted) {
                exchange.sendResponseHeaders(409, -1)
                return
            }
            val receipt = Json.write(mapOf("opId" to edit.path("opId"), "revision" to revision)).toByteArray()
            exchange.sendResponseHeaders(200, receipt.size.toLong())
            exchange.responseBody.write(receipt)
        }

        override fun close() {
            server.stop(0)
            client.close()
        }
    }

    private fun page(markdown: String): JsonNode =
        Json.read(Json.write(mapOf("documentId" to "doc", "version" to 1, "markdown" to markdown, "contiguous" to true)))
}

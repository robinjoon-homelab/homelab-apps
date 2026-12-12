package homelab

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ModuleRegistryTest {
    @TempDir lateinit var root: File

    private val entry = """{"capabilities":[],"imageRepository":"apps/a","javaImageVersion":"25.0.5.1_2"}"""

    @Test
    fun `ID and repository length limits are inclusive`() {
        val id = "a-".repeat(24) + "ab"
        val repository = "a/b.c_d-" + "x".repeat(245)
        writeModule(id)
        val registry = parse("""{"$id":${entry.replace("apps/a", repository)}}""")
        assertEquals(setOf(":apps:$id"), registry.keys)
        rejects("""{"${id}1":$entry}""", "Invalid app id")
        rejects("""{"$id":${entry.replace("apps/a", repository + "1")}}""", "Invalid image repository")
    }

    @Test
    fun `duplicate or missing fields and malformed IDs fail closed`() {
        rejects("""{"a":$entry,"a":$entry}""", "Duplicate")
        rejects("""{"a":{"capabilities":[],${entry.drop(1)}}""", "Duplicate")
        rejects("""{"a":${entry.replace("\"capabilities\":[],", "")}}""", "registration fields")
        rejects("""{"a":{"releaseMode":"auto",${entry.drop(1)}}""", "registration fields")
        for (id in listOf("-a", "a-", "a--b", "A", "a.b", "")) rejects("""{"$id":$entry}""", "Invalid app id")
    }

    @Test
    fun `reject malformed repository names image tags and capability lists`() {
        for (image in listOf("a//b", "a:b", "../a", "A/b", "a-")) {
            rejects("""{"a":${entry.replace("apps/a", image)}}""", "Invalid image repository")
        }
        for (version in listOf("25", "null", "\"25..0\"", "\"25-ea\"", "\"25_\"")) {
            rejects("""{"a":${entry.replace("\"25.0.5.1_2\"", version)}}""", "Invalid Temurin version")
        }
        rejects("""{"a":${entry.replace("[]", "[1]")}}""", "Invalid capabilities")
        rejects("""{"a":${entry.replace("[]", """["react-vite","react-vite"]""")}}""", "Duplicate capability")
        for (name in listOf("architecture-tests", "unknown")) {
            rejects("""{"a":${entry.replace("[]", """["$name"]""")}}""", "Unknown capability")
        }
    }

    @Test
    fun `discover unregistered apps and require both sides of CLI registration`() {
        val app = """{"a":$entry}"""
        val cli = app.replace("[]", """["kotlin-cli"]""")
        writeModule("a")
        rejects(cli, "Missing modules: [:apps:a:cli]")
        writeModule("a/cli")
        rejects(app, "Unregistered modules: [:apps:a:cli]")
        assertEquals(setOf(":apps:a", ":apps:a:cli"), parse(cli).keys)
        writeModule("b")
        rejects(cli, "Unregistered modules: [:apps:b]")
    }

    private fun writeModule(path: String) {
        val module = root.resolve("apps/$path")
        module.mkdirs()
        module.resolve("build.gradle.kts").writeText("plugins { base }")
    }

    private fun parse(json: String) = ModuleRegistry().apply { readApps(json) }.validated(root)

    private fun rejects(
        json: String,
        reason: String,
    ) {
        val failure = assertThrows(Exception::class.java) { parse(json) }
        assertTrue(failure.message.orEmpty().contains(reason), failure.message)
    }
}

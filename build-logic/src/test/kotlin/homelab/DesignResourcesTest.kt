package homelab

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DesignResourcesTest {
    @TempDir lateinit var root: File

    @Test
    fun `only a registered server with the corresponding UI receives each asset`() {
        val catalog = "platform/design-systems/minimal/0.1.0/catalog.json"
        val widget = "platform/design-systems/homelab/0.2.0/index.js"
        val react = policy("react-vite")
        val kit = policy("thymeleaf-kit")
        react.sourceFile("processResources", root.resolve(catalog))
        react.sourceFile("processResources", root.resolve("platform/design-systems/registry.json"))
        kit.sourceFile("processResources", root.resolve(widget))
        for ((consumer, file) in listOf(react to widget, kit to catalog, policy("api") to widget)) {
            assertThrows(IllegalStateException::class.java) { consumer.sourceFile("processResources", root.resolve(file)) }
        }
        for (invalid in listOf("sync.py", "homelab/0.2.0/index.js", "../secrets/catalog.json", "a/dev/catalog.json")) {
            assertThrows(IllegalStateException::class.java) {
                react.sourceFile("processResources", root.resolve("platform/design-systems/$invalid"))
            }
        }
        assertThrows(IllegalStateException::class.java) { react.sourceFile("main", root.resolve(catalog)) }
        assertEquals(null, DesignResources.forModule(Module(":samples:demo", Role.SAMPLE, setOf("thymeleaf-kit"))))
    }

    private fun policy(capability: String): DependencyPolicy {
        val module = Module(":apps:example", Role.SERVER, setOf(capability))
        return DependencyPolicy(module.path, mapOf(module.path to module), root.canonicalFile)
    }
}

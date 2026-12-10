package homelab.thymeleaf

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.walk

class ThymeleafSourcesTest {
    // Keyed by path relative to the template root, which is what the rules classify a template by.
    private fun templatesUnder(templateRoot: Path): Map<String, String> =
        templateRoot
            .walk()
            .filter { it.isRegularFile() && it.extension == "html" }
            .associate { it.relativeTo(templateRoot).invariantSeparatorsPathString to it.readText() }

    @Test
    fun `every template follows the source rules`() {
        val appTemplates = templatesUnder(Path.of("src/main/resources/templates"))
        val kitTemplates = templatesUnder(Path.of(System.getProperty("ui.kitRoot"), "src/main/resources/templates"))
        for (templates in listOf(appTemplates, kitTemplates)) {
            assertThat(templates).isNotEmpty
            assertThat(templates.flatMap { (path, source) -> ThymeleafSourceRules.check(path, source) }).isEmpty()
        }
    }

    // Kit files are hash-locked, so an app URL in one would stop an existing app from keeping its own URLs.
    @Test
    fun `kit templates contain no application urls`() {
        val kitTemplates = templatesUnder(Path.of(System.getProperty("ui.kitRoot"), "src/main/resources/templates"))

        assertThat(kitTemplates).isNotEmpty
        assertThat(kitTemplates.filterValues { "/admin" in it }.keys).isEmpty()
    }
}

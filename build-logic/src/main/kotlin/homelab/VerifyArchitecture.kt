package homelab

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.TaskAction
import javax.xml.parsers.DocumentBuilderFactory

abstract class VerifyArchitecture : DefaultTask() {
    @get:InputFiles abstract val results: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        // A server can compile with the shared fixture yet forget to register its own suite.
        val reports = results.asFileTree.matching { include("TEST-*.HexagonalArchitectureTest.xml") }
        require(reports.files.size == 1) { "$path requires a HexagonalArchitectureTest suite" }
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        val suite = factory.newDocumentBuilder().parse(reports.singleFile).documentElement
        require(suite.getAttribute("tests").toInt() > 0 && suite.getAttribute("skipped") == "0") {
            "$path requires the architecture tests to run"
        }
    }
}

package homelab

import org.gradle.api.Project
import org.gradle.api.file.FileTree

// Only UI servers consume the static releases. Samples, CLIs and backend-only apps stay independent.
internal enum class DesignResources(
    val destination: String,
) {
    CATALOG("design-systems/"),
    WIDGETS("static/design-systems/"),
    ;

    fun includes(relative: String): Boolean =
        when (this) {
            CATALOG -> relative == "registry.json" || catalog.matches(relative)
            WIDGETS -> relative in widgets
        }

    fun sources(project: Project): FileTree =
        project.isolated.rootProject.projectDirectory
            .dir("platform/design-systems")
            .asFileTree.matching {
                include { it.isDirectory || includes(it.relativePath.pathString) }
            }

    companion object {
        private val catalog = Regex("[a-z][a-z0-9]*(?:-[a-z0-9]+)*/[0-9]+[.][0-9]+[.][0-9]+/catalog[.]json")
        private val widgets = setOf("index.js", "homelab.css", "THIRD_PARTY_NOTICES.md").map { "homelab/0.2.0/$it" }.toSet()

        fun forModule(module: Module?): DesignResources? =
            when {
                module?.role != Role.SERVER -> null
                "react-vite" in module.capabilities -> CATALOG
                "thymeleaf-kit" in module.capabilities -> WIDGETS
                else -> null
            }
    }
}

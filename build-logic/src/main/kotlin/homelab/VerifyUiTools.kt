package homelab

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import tools.jackson.databind.json.JsonMapper
import java.util.Properties

internal fun Project.registerUiVerification(modules: Collection<Module>) {
    val kit = modules.singleOrNull { it.role == Role.UI } ?: return
    val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
    val directory = layout.projectDirectory.dir(kit.path.drop(1).replace(':', '/'))
    val react = modules.filter { "react-vite" in it.capabilities }
    val verify =
        tasks.register<VerifyUiTools>("verifyUiTools") {
            node.set(catalog.findVersion("node").get().requiredVersion)
            pnpm.set(catalog.findVersion("pnpm").get().requiredVersion)
            exported.set(directory.file("config/ui/tool-versions.properties"))
            manifests.from(directory.file("package.json"))
            manifests.from(react.map { it.path.drop(1).replace(':', '/') + "/frontend/package.json" })
        }
    tasks.named("check") { dependsOn(verify) }
}

abstract class VerifyUiTools : DefaultTask() {
    @get:Input abstract val node: Property<String>

    @get:Input abstract val pnpm: Property<String>

    @get:InputFile abstract val exported: RegularFileProperty

    @get:InputFiles abstract val manifests: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val versions = Properties()
        exported
            .get()
            .asFile
            .inputStream()
            .use(versions::load)
        require(versions["node"] == node.get() && versions["pnpm"] == pnpm.get()) {
            "Exported Node/pnpm versions must match libs.versions.toml"
        }
        val packages = manifests.files.associateWith { JsonMapper.shared().readTree(it) }
        for ((file, manifest) in packages) {
            require(manifest.path("packageManager").asString() == "pnpm@${pnpm.get()}") {
                "$file must declare pnpm@${pnpm.get()}"
            }
        }
        for (name in listOf("@eslint/js", "eslint", "globals", "prettier")) {
            val declared =
                packages.mapValues {
                    it.value
                        .path("devDependencies")
                        .path(name)
                        .asString("")
                }
            require(
                declared.values
                    .distinct()
                    .singleOrNull()
                    ?.matches(Regex("""\d+\.\d+\.\d+""")) == true,
            ) {
                "Expected one pinned version of $name: $declared"
            }
        }
    }
}

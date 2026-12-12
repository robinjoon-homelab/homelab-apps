package homelab

import org.gradle.api.Plugin
import org.gradle.api.initialization.Settings

class HomelabSettings : Plugin<Settings> {
    override fun apply(settings: Settings) {
        val registry = ModuleRegistry()
        settings.extensions.add("homelab", registry)
        settings.gradle.settingsEvaluated {
            val manifest = layout.settingsDirectory.file("delivery/apps.json")
            registry.readApps(providers.fileContents(manifest).asText.get())
            val modules = registry.validated(settingsDir)
            include(*modules.keys.toTypedArray())
            gradle.lifecycle.beforeProject {
                if (path == ":") {
                    pluginManager.withPlugin("base") {
                        registerUiVerification(modules.values)
                        for (name in listOf("build", "check")) {
                            tasks.named(name) { dependsOn(modules.keys.map { "$it:$name" }) }
                        }
                    }
                }
                enforceBoundaries(modules)
                modules[path]?.let { module ->
                    extensions.add("homelabModule", module)
                }
            }
            gradle.lifecycle.afterProject {
                val module = modules[path]
                if (module != null) {
                    require(pluginManager.hasPlugin(module.role.convention)) {
                        "$path requires ${module.role.convention}"
                    }
                    if (module.spring || module.role == Role.CLI) verifyPackaging(module)
                } else {
                    require(path == ":" || modules.keys.any { it.startsWith("$path:") }) { "Unregistered module $path" }
                }
            }
        }
    }
}

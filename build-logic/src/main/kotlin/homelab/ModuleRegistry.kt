package homelab

import tools.jackson.core.StreamReadFeature
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.io.File
import java.io.Serializable

enum class Role(
    val convention: String,
) {
    SERVER("homelab.spring-app"),
    SAMPLE("homelab.spring-app"),
    CLI("homelab.quality"),
    RULES("homelab.kotlin"),
    UI("homelab.test-support"),
    TEST_SUPPORT("homelab.test-support"),
    LIBRARY("homelab.quality"),
    VERSIONS("java-platform"),
}

data class Module(
    val path: String,
    val role: Role,
    val capabilities: Set<String> = emptySet(),
) : Serializable {
    val spring get() = role == Role.SERVER || role == Role.SAMPLE
}

class ModuleRegistry {
    private val registrations = mutableMapOf<String, Module>()

    fun platform(
        name: String,
        role: Role,
    ) {
        require(role !in setOf(Role.SERVER, Role.SAMPLE, Role.CLI))
        register(Module(":platform:$name", role))
    }

    fun sample(
        name: String,
        vararg capabilities: String,
    ) {
        register(Module(":samples:$name", Role.SAMPLE, capabilities.toSet()))
    }

    private fun register(module: Module) {
        require(registrations.putIfAbsent(module.path, module) == null) { "Duplicate module ${module.path}" }
    }

    internal fun readApps(json: String) {
        val mapper =
            JsonMapper
                .builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .build()
        val apps = mapper.readTree(json)
        require(apps.isObject && !apps.isEmpty) { "delivery/apps.json must register at least one app" }
        for ((id, entry) in apps.properties()) {
            require(id.length <= 50 && id.matches(Regex("[a-z0-9]+(?:-[a-z0-9]+)*"))) { "Invalid app id: $id" }
            validateImage(id, entry)
            val capabilities = entry.path("capabilities")
            require(capabilities.isArray && capabilities.all(JsonNode::isString)) { "Invalid capabilities for $id" }
            val names = capabilities.asSequence().map { it.asString() }.toSet()
            require(names.size == capabilities.size()) { "Duplicate capability for $id" }
            register(Module(":apps:$id", Role.SERVER, names))
            if ("kotlin-cli" in names) register(Module(":apps:$id:cli", Role.CLI))
        }
    }

    private fun validateImage(
        id: String,
        entry: JsonNode,
    ) {
        require(entry.isObject && entry.propertyNames().toSet() == setOf("capabilities", "imageRepository", "javaImageVersion")) {
            "Invalid app registration fields for $id"
        }
        val image = entry.path("imageRepository")
        require(image.isString && image.asString().length <= 253 && image.asString().matches(Regex("[a-z0-9]+(?:[._/-][a-z0-9]+)*"))) {
            "Invalid image repository for $id"
        }
        val version = entry.path("javaImageVersion")
        require(version.isString && version.asString().matches(Regex("[0-9]+(?:[._][0-9]+)*"))) {
            "Invalid Temurin version for $id"
        }
    }

    internal fun validated(root: File): Map<String, Module> {
        val capabilities = registrations.values.filter { it.optional }.map { it.path.substringAfterLast(':') }
        for (module in registrations.values) {
            val allowed = if (module.role == Role.SERVER) capabilities + "kotlin-cli" else capabilities
            val unknown = module.capabilities - allowed.toSet() - "react-vite"
            require(unknown.isEmpty()) { "Unknown capability $unknown for ${module.path}" }
        }
        val files = listOf("apps", "platform", "samples").flatMap { modulesIn(root.resolve(it)) }.toSet()
        require(files == registrations.keys) {
            "Unregistered modules: ${files - registrations.keys}. Missing modules: ${registrations.keys - files}"
        }
        return registrations.toMap()
    }

    private val Module.optional: Boolean
        get() = role in setOf(Role.TEST_SUPPORT, Role.LIBRARY, Role.UI) && path != ":platform:architecture-tests"

    private fun modulesIn(parent: File): List<String> {
        val directories = parent.listFiles().orEmpty().filter { it.isDirectory }
        return directories.flatMap { dir ->
            listOf(dir, dir.resolve("cli"))
                .filter { it.resolve("build.gradle.kts").isFile }
                .map { ":${parent.name}:${it.relativeTo(parent).invariantSeparatorsPath.replace('/', ':')}" }
        }
    }
}

package homelab

import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.attributes.Attribute
import java.io.File
import java.io.Serializable
import java.util.jar.JarFile

const val TEST_CONTRACT_MARKER = "Homelab-Test-Contracts"
internal val testContractVariant = Attribute.of("homelab.test-contracts", String::class.java)

internal fun JarFile.requireProductionArtifact(scope: String) {
    require(manifest?.mainAttributes?.getValue(TEST_CONTRACT_MARKER) == null) {
        "Test contract artifact in production: $scope -> $name"
    }
}

internal class DependencyPolicy(
    val source: String,
    private val modules: Map<String, Module>,
    private val root: File,
) : Serializable {
    private val module = modules[source]
    private val directories =
        modules.keys
            .sortedByDescending { it.length }
            .associateWith { root.resolve(it.drop(1).replace(':', '/')) }

    fun project(
        scope: String,
        target: String,
        targetConfiguration: String? = null,
    ) {
        val destination = modules[target]
        if (targetConfiguration?.endsWith("TestContracts") == true) {
            require(destination?.role == Role.LIBRARY && scope in testScopes) {
                "Forbidden test contract: $source [$scope] -> $target [$targetConfiguration]"
            }
        }
        val enabled = target.substringAfterLast(':') in module?.capabilities.orEmpty()
        val server = module?.spring == true
        val allowed =
            when (destination?.role) {
                Role.VERSIONS -> module?.role in versionConsumers && scope in jvmScopes
                Role.RULES -> module != null && module.role != Role.RULES && scope == "detektPlugins"
                Role.TEST_SUPPORT -> server && scope in testScopes && (target == ":platform:architecture-tests" || enabled)
                Role.LIBRARY -> server && enabled && scope in jvmScopes
                Role.UI -> server && enabled && scope in setOf("kitTests", "kitAssets", "testCompileClasspath")
                else -> false
            }
        require(allowed) { "Forbidden project dependency: $source [$scope] -> $target" }
    }

    fun component(
        scope: String,
        id: ComponentIdentifier,
    ) {
        when (id) {
            is ProjectComponentIdentifier -> {
                require(id.build.buildPath == ":") { "Foreign build: $source [$scope] -> ${id.displayName}" }
                project(scope, id.projectPath)
            }

            is ModuleComponentIdentifier -> {
                external(scope, id)
            }

            else -> {
                error("Unidentified dependency: $source [$scope] -> ${id.displayName}")
            }
        }
    }

    private fun external(
        scope: String,
        id: ModuleComponentIdentifier,
    ) {
        if (scope !in jvmScopes || module == null) return
        if (module.role == Role.CLI) {
            val allowed = "${id.group}:${id.module}" in cliModules || (scope in testScopes && id.group in junitGroups + "org.jspecify")
            require(allowed) { "CLI dependency: $source [$scope] -> ${id.displayName}" }
        }
        if (module.spring && scope !in testScopes) {
            require(id.group !in testGroups && id.group !in junitGroups) {
                "Test dependency in production: $source [$scope] -> ${id.displayName}"
            }
        }
    }

    fun artifact(
        scope: String,
        id: ComponentIdentifier,
        file: File,
    ) {
        component(scope, id)
        val owner = owner(file)
        val expected = (id as? ProjectComponentIdentifier)?.projectPath
        require(owner == expected) { forbiddenFile(scope, file) }
    }

    fun sourceFile(
        scope: String,
        file: File,
    ) {
        val owner = owner(file)
        if (owner == source) return
        if (scope == "processResources" && owner == null) {
            val relative = file.canonicalFile.relativeTo(root.resolve("platform/design-systems")).invariantSeparatorsPath
            if (DesignResources.forModule(module)?.includes(relative) == true) return
        }
        if (scope == "processResources" && owner == ":platform:thymeleaf-kit") {
            project("kitAssets", owner)
            val kit = directories.getValue(owner).resolve("src/main/resources")
            val path = file.canonicalFile.relativeTo(kit).invariantSeparatorsPath
            if (listOf("static/ui/", "templates/ui/", "templates/error/").any(path::startsWith)) return
        }
        error(forbiddenFile(scope, file))
    }

    fun forbiddenFile(
        scope: String,
        file: File,
    ): String = "Forbidden file: $source [$scope] -> ${owner(file) ?: "unregistered"} ($file)"

    private fun owner(file: File): String? {
        val actual = file.canonicalFile
        return directories.entries.firstOrNull { actual.startsWith(it.value) }?.key
    }

    companion object {
        private val versionConsumers = setOf(Role.SERVER, Role.SAMPLE, Role.TEST_SUPPORT, Role.LIBRARY, Role.UI)
        private val testScopes =
            setOf("testImplementation", "testCompileOnly", "testRuntimeOnly", "testCompileClasspath", "testRuntimeClasspath")
        private val jvmScopes =
            testScopes +
                setOf(
                    "api",
                    "implementation",
                    "compileOnly",
                    "runtimeOnly",
                    "compileClasspath",
                    "runtimeClasspath",
                    "productionRuntimeClasspath",
                )
        private val cliModules =
            setOf(
                "org.jetbrains.kotlin:kotlin-stdlib",
                "org.jetbrains:annotations",
                "tools.jackson.core:jackson-core",
                "tools.jackson.core:jackson-databind",
                "com.fasterxml.jackson.core:jackson-annotations",
                "tools.jackson:jackson-bom",
            )
        private val junitGroups = setOf("org.junit", "org.junit.jupiter", "org.junit.platform", "org.opentest4j", "org.apiguardian")
        private val testGroups =
            setOf(
                "org.springframework.modulith",
                "com.tngtech.archunit",
                "dev.detekt",
                "org.assertj",
                "io.mockk",
                "io.zonky.test",
                "io.zonky.test.postgres",
                "org.mockito",
            )
    }
}

plugins {
    base
    kotlin("multiplatform") version "2.5.0" apply false
    kotlin("jvm") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0" apply false
    kotlin("plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.compose") version "1.13.0" apply false
    id("com.android.kotlin.multiplatform.library") version "9.5.2" apply false
    id("com.android.application") version "9.5.2" apply false
}

val allowedDependencies = mapOf(
    ":editor-core" to emptySet(),
    ":shared" to setOf(":editor-core"),
    ":composeApp" to setOf(":shared", ":editor-core"),
    ":androidApp" to setOf(":composeApp"),
    ":desktopApp" to setOf(":composeApp"),
)

val checkArchitecture = tasks.register("checkArchitecture") {
    group = "verification"
    doLast {
        check(rootProject.subprojects.map { it.path }.toSet() == allowedDependencies.keys)
        rootProject.subprojects.forEach { module ->
            val allowed = allowedDependencies.getValue(module.path)
            val dependencies = module.configurations.flatMap { it.dependencies }
            val projects = dependencies.filterIsInstance<ProjectDependency>().map { it.path }.toSet() - module.path
            check(allowed.containsAll(projects)) { "${module.path} cannot depend on ${projects - allowed}" }
            val forbidden = dependencies.filterIsInstance<ExternalModuleDependency>().filter {
                val group = it.group.orEmpty()
                when (module.path) {
                    ":editor-core" -> group.startsWith("io.ktor") || group.startsWith("com.squareup.okio") ||
                        group.contains("compose") || it.name.startsWith("kotlinx-coroutines")
                    ":shared" -> group.contains("compose")
                    ":composeApp" -> group.startsWith("io.ktor")
                    else -> false
                } || group == "androidx.webkit" || group.startsWith("org.cef")
            }
            check(forbidden.isEmpty()) { "${module.path} forbidden dependencies: $forbidden" }
        }
    }
}

tasks.check {
    dependsOn(checkArchitecture)
}

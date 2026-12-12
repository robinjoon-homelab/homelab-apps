import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jlleitschuh.gradle.ktlint.tasks.KtLintCheckTask

plugins {
    kotlin("jvm")
    id("org.jlleitschuh.gradle.ktlint")
}

kotlin { jvmToolchain(25) }

dependencyLocking { lockMode.set(LockMode.STRICT) }
configurations.runtimeClasspath { resolutionStrategy.activateDependencyLocking() }
configurations.testRuntimeClasspath { resolutionStrategy.activateDependencyLocking() }

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

ktlint {
    version.set(catalog.findVersion("ktlint-engine").get().requiredVersion)
    ignoreFailures.set(false)
}

// Finish formatting before parallel checks and compilers read the same source files.
tasks.withType<KtLintCheckTask>().configureEach {
    dependsOn(tasks.ktlintFormat)
}

tasks.withType<KotlinCompile>().configureEach {
    dependsOn(tasks.ktlintCheck)
}

tasks.withType<Test>().configureEach {
    dependsOn(tasks.ktlintCheck)
    useJUnitPlatform()
}

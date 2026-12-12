import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jlleitschuh.gradle.ktlint.tasks.KtLintCheckTask
import org.jlleitschuh.gradle.ktlint.tasks.KtLintFormatTask

plugins {
    kotlin("jvm")
    id("org.jlleitschuh.gradle.ktlint")
}

repositories {
    mavenCentral()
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

// Shared sources may be checked by several apps in parallel. Only their owner may rewrite them.
val projectRoot = layout.projectDirectory.asFile.toPath()
tasks.withType<KtLintFormatTask>().configureEach {
    exclude { !it.file.toPath().startsWith(projectRoot) }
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

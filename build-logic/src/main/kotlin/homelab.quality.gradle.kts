import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.FailOnSeverity

plugins {
    id("homelab.kotlin")
    id("dev.detekt")
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
val detektConfig = rootProject.file("config/detekt/detekt.yml")
val detektTestConfig = rootProject.file("config/detekt/test.yml")

dependencies {
    detektPlugins(project(":platform:quality-rules"))
}

detekt {
    toolVersion.set(catalog.findVersion("detekt").get().requiredVersion)
    config.setFrom(detektConfig)
    buildUponDefaultConfig.set(false)
    ignoreFailures.set(false)
    failOnSeverity.set(FailOnSeverity.Error)
}

tasks.withType<Detekt>().configureEach {
    baseline.unset()
    baseline.unsetConvention()
}

tasks.named<Detekt>("detektTest") {
    config.setFrom(detektConfig, detektTestConfig)
    classpath.setFrom(configurations.testCompileClasspath, sourceSets.main.get().output, sourceSets.test.get().output)
    friendPaths.setFrom(sourceSets.main.get().output.classesDirs)
}

tasks.named<Detekt>("detekt") {
    setSource(files())
    dependsOn("detektMain", "detektTest")
}

tasks.test {
    dependsOn("detektMain", "detektTest", ":platform:quality-rules:test")
}

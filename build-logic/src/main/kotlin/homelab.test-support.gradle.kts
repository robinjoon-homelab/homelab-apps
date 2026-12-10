import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.FailOnSeverity

plugins {
    id("homelab.kotlin")
    id("dev.detekt")
}

dependencies {
    detektPlugins(project(":platform:quality-rules"))
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

detekt {
    toolVersion.set(catalog.findVersion("detekt").get().requiredVersion)
    // The helpers published from src/main follow the same test policy as their fixtures.
    config.setFrom(rootProject.files("config/detekt/detekt.yml", "config/detekt/test.yml"))
    buildUponDefaultConfig.set(false)
    ignoreFailures.set(false)
    failOnSeverity.set(FailOnSeverity.Warning)
}

tasks.withType<Detekt>().configureEach {
    baseline.unset()
    baseline.unsetConvention()
}

tasks.named<Detekt>("detekt") {
    setSource(files())
    dependsOn("detektMain", "detektTest")
}

// App builds already depend on the test task of each support module they consume.
tasks.test {
    dependsOn("detekt")
}

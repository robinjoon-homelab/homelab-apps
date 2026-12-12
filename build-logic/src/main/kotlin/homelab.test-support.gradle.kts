import dev.detekt.gradle.extensions.FailOnSeverity

plugins {
    id("homelab.quality")
}

// Helpers published from src/main follow the same test policy as their fixtures.
val configDir = isolated.rootProject.projectDirectory.dir("config/detekt")
detekt {
    config.setFrom(configDir.file("detekt.yml"), configDir.file("test.yml"))
    failOnSeverity.set(FailOnSeverity.Warning)
}

import org.jlleitschuh.gradle.ktlint.tasks.BaseKtLintCheckTask
import org.jlleitschuh.gradle.ktlint.tasks.KtLintCheckTask

plugins {
    base
    id("org.jlleitschuh.gradle.ktlint")
}

repositories { mavenCentral() }

ktlint { version.set(libs.versions.ktlint.engine) }

// Each app compiles and runs these tests. The kit owns their formatting.
tasks.withType<BaseKtLintCheckTask>().configureEach {
    source(layout.projectDirectory.dir("src/test/kotlin"))
}
tasks.withType<KtLintCheckTask>().configureEach {
    dependsOn(tasks.ktlintFormat)
}

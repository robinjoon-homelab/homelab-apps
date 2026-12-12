import dev.detekt.gradle.Detekt
import homelab.VerifyClasspath

plugins {
    id("homelab.quality")
    application
}

application {
    applicationName = "adocs"
    mainClass.set("xyz.robinjoon.adocs.MainKt")
}

dependencies {
    implementation(libs.jackson.databind)
    testImplementation(platform(libs.junit.bom))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val cliDetektConfig = layout.projectDirectory.file("detekt.yml")
tasks.withType<Detekt>().configureEach {
    config.from(cliDetektConfig)
}

val cliName = application.applicationName
val cliBin = layout.buildDirectory.dir("install/$cliName/bin")
val windows = System.getProperty("os.name").startsWith("Windows")
val installedHelp =
    tasks.register<Exec>("installedHelp") {
        dependsOn(tasks.installDist)
        val executable = cliBin.get().file(if (windows) "$cliName.bat" else cliName).asFile
        commandLine(if (windows) listOf("cmd", "/c", executable.path, "help") else listOf(executable.path, "help"))
    }
tasks.check { dependsOn(installedHelp) }

tasks.named<VerifyClasspath>("verifyRuntimeClasspath") {
    requiredModules.add(libs.jackson.databind.map { it.toString() })
}

import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

kotlin.sourceSets["main"].kotlin.srcDir("../platform/src/main/kotlin")

dependencies {
    testImplementation(kotlin("test-junit"))
    implementation(project(":composeApp"))
    implementation("org.jetbrains.compose.ui:ui:1.13.0")
    implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
}

val macGestureAccess = "--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED"
val macOSHost = System.getProperty("os.name").startsWith("Mac")

tasks.test {
    if (macOSHost) jvmArgs(macGestureAccess)
}

compose.desktop {
    application {
        if (macOSHost) jvmArgs += listOf(macGestureAccess)
        mainClass = "xyz.robinjoon.agentdocs.client.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "Agent Docs"
            packageVersion = "1.2.2"
            modules("java.net.http", "jdk.crypto.ec", "java.management", "jdk.unsupported", "jdk.httpserver")
            macOS {
                bundleID = "xyz.robinjoon.agentdocs.client"
                iconFile.set(project.file("src/main/icons/AgentDocs.icns"))
            }
        }
    }
}

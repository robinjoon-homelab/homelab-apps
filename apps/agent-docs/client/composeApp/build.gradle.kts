plugins {
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

kotlin {
    android {
        namespace = "xyz.robinjoon.agentdocs.client.composeApp"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26
        androidResources { enable = true }
        withHostTest {}
    }
    jvm("desktop")

    sourceSets {
        androidMain { kotlin.srcDir("src/jvmFiles/kotlin") }
        getByName("desktopMain").kotlin.srcDir("src/jvmFiles/kotlin")
        androidMain.dependencies { implementation("androidx.activity:activity-compose:1.13.0") }
        commonMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            implementation(project(":editor-core"))
            implementation(project(":shared"))
            implementation("org.jetbrains.compose.runtime:runtime:1.13.0")
            implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
            implementation("org.jetbrains.compose.ui:ui:1.13.0")
            implementation("org.jetbrains.compose.material3:material3:1.13.0")
            implementation("org.jetbrains.androidx.navigationevent:navigationevent-compose:1.1.0")
            implementation("org.jetbrains.compose.components:components-resources:1.13.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        }
        commonTest.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
            implementation(kotlin("test"))
        }
        // Editor UI tests drive DocumentEditor headless with runComposeUiTest, on the desktop JVM only.
        getByName("desktopTest").dependencies {
            implementation("org.jetbrains.compose.ui:ui-test:1.13.0")
        }
    }
}

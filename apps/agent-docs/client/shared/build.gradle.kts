plugins {
    kotlin("plugin.serialization")
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

kotlin {
    android {
        namespace = "xyz.robinjoon.agentdocs.client.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26
        withHostTest {}
        withDeviceTest {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            implementation(project(":editor-core"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            implementation("com.squareup.okio:okio:3.18.2")
            implementation("io.ktor:ktor-client-core:3.6.3")
        }
        androidMain.dependencies {
            implementation("io.ktor:ktor-client-okhttp:3.6.3")
        }
        getByName("desktopMain") {
            dependencies {
                implementation("io.ktor:ktor-client-cio:3.6.3")
                implementation("net.java.dev.jna:jna:5.17.0")
            }
        }
        getByName("androidDeviceTest") {
            dependencies {
                implementation("androidx.test:runner:1.7.0")
                implementation(kotlin("test-junit"))
            }
        }
        commonTest.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
            implementation("io.ktor:ktor-client-mock:3.6.3")
            implementation(kotlin("test"))
        }
    }
}

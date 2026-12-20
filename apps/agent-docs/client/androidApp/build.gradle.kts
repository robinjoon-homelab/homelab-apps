plugins {
    id("com.android.application")
    kotlin("plugin.compose")
}

android {
    namespace = "xyz.robinjoon.agentdocs.client"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "xyz.robinjoon.agentdocs.client"
        minSdk = 26
        targetSdk = 37
        versionCode = 5
        versionName = "1.2.2"
    }
    sourceSets["main"].kotlin.directories.add("../platform/src/main/kotlin")
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":composeApp"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.compose.foundation:foundation-layout:1.11.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    testImplementation(kotlin("test-junit"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}

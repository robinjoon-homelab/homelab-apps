pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "agent-docs-client"
include(":editor-core", ":shared", ":composeApp", ":androidApp", ":desktopApp")

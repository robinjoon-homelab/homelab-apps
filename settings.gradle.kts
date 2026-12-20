import homelab.Role

pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("homelab.settings")
}

rootProject.name = "homelab-apps"

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        ivy {
            name = "Node.js"
            url = uri("https://nodejs.org/dist")
            patternLayout { artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]") }
            metadataSources { artifact() }
            content { includeModule("org.nodejs", "node") }
        }
    }
}

homelab {
    platform("server-versions", Role.VERSIONS)
    platform("admin-login", Role.LIBRARY)
    platform("ai-client", Role.LIBRARY)
    platform("quality-rules", Role.RULES)
    platform("architecture-tests", Role.TEST_SUPPORT)
    platform("h2-test-support", Role.TEST_SUPPORT)
    platform("postgres-test-support", Role.TEST_SUPPORT)
    platform("thymeleaf-kit", Role.UI)
    sample("architecture", "thymeleaf-kit", "h2-test-support")
}

import groovy.json.JsonSlurper

pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "homelab-apps"
include(":platform:quality-rules", ":platform:architecture-tests", ":platform:postgres-test-support")
include(":platform:thymeleaf-kit", ":platform:server-versions")

val registry = JsonSlurper().parse(file("delivery/apps.json")) as Map<*, *>
val appCapabilities =
    registry.entries.associate { (id, entry) ->
        require(id is String && id.matches(Regex("[a-z0-9]+(-[a-z0-9]+)*"))) { "Invalid app id: $id" }
        val capabilities = (entry as Map<*, *>)["capabilities"] as List<*>
        ":apps:$id" to capabilities.map { it as String }.toSet()
    }

for ((app, capabilities) in appCapabilities) {
    include(app)
    if ("kotlin-cli" in capabilities) include("$app:cli")
}
gradle.beforeProject {
    appCapabilities[path]?.let { extensions.extraProperties["homelabCapabilities"] = it }
}

plugins {
    base
    // Share one plugin classloader with apps and with the Kotlin/ktlint platform projects.
    id("homelab.spring-app") apply false
}

fun appOwner(path: String): String? =
    if (path.startsWith(":apps:")) path.removePrefix(":apps:").substringBefore(':') else null

// Check declared edges, including test/tool configurations, before executing tasks or resolving artifacts.
// An edge entering an app must come from the same app. This also cuts every indirect path through shared code.
gradle.projectsEvaluated {
    for (source in allprojects) {
        for (configuration in source.configurations) {
            configuration.dependencies.withType<ProjectDependency>().all {
                val owner = appOwner(path)
                require(owner == null || owner == appOwner(source.path)) {
                    "Forbidden project dependency: ${source.path} [${configuration.name}] -> $path"
                }
            }
        }
    }
}

tasks.wrapper {
    gradleVersion = "9.3.0"
    distributionSha256Sum = "0d585f69da091fc5b2beced877feab55a3064d43b8a1d46aeb07996b0915e0e0"
}

subprojects {
    pluginManager.withPlugin("base") {
        val childBuild = tasks.named("build")
        val childCheck = tasks.named("check")
        rootProject.tasks.named("build") { dependsOn(childBuild) }
        rootProject.tasks.named("check") { dependsOn(childCheck) }
    }
}

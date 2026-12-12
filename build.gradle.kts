plugins {
    base
    // Share one plugin classloader with apps and with the Kotlin/ktlint platform projects.
    id("homelab.spring-app") apply false
}

tasks.wrapper {
    gradleVersion = "9.3.0"
    distributionSha256Sum = "0d585f69da091fc5b2beced877feab55a3064d43b8a1d46aeb07996b0915e0e0"
}

val conventionsCheck = gradle.includedBuild("build-logic").task(":check")
tasks.check { dependsOn(conventionsCheck) }

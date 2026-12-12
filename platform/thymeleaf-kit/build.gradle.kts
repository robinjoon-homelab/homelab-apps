plugins {
    id("homelab.test-support")
}

// Compile once. Each consumer runs these tests in its own working directory.
kotlin.sourceSets.main { kotlin.srcDir("src/test/kotlin") }
kotlin.sourceSets.test { kotlin.setSrcDirs(emptyList<String>()) }
sourceSets.main { resources.setSrcDirs(emptyList<String>()) }

dependencies {
    implementation(platform(project(":platform:server-versions")))
    implementation("org.junit.jupiter:junit-jupiter")
    implementation("org.assertj:assertj-core")
    implementation(libs.jsoup)
}

val uiTestClasses by configurations.consumable("uiTestClasses")
val uiResources by configurations.consumable("uiResources")
artifacts {
    add(uiTestClasses.name, tasks.compileKotlin.flatMap { it.destinationDirectory })
    add(uiResources.name, layout.projectDirectory.dir("src/main/resources"))
}

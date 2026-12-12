import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-dsl`
}

// Gradle 9.3 compiles convention plugins with its embedded Kotlin compiler.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin.compilerOptions.jvmTarget.set(JvmTarget.JVM_17)

gradlePlugin {
    plugins {
        register("homelabSettings") {
            id = "homelab.settings"
            implementationClass = "homelab.HomelabSettings"
        }
    }
}

tasks.test {
    useJUnitPlatform()
    val catalog = layout.projectDirectory.file("../gradle/libs.versions.toml")
    inputs.file(catalog)
    systemProperty("homelab.catalog", catalog.asFile.absolutePath)
}

dependencies {
    implementation(libs.jackson.databind)
    testImplementation(gradleTestKit())
    testImplementation(platform(libs.junit.bom))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    implementation(libs.kotlin.plugin)
    implementation(libs.spring.compiler.plugin)
    implementation(libs.boot.plugin)
    implementation(libs.detekt.plugin)
    implementation(libs.ktlint.plugin)
    implementation(libs.asciidoctor.plugin)
    implementation(libs.node.plugin)
}

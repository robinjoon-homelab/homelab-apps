import dev.detekt.gradle.extensions.FailOnSeverity
import homelab.VerifyClasspath

plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

tasks.compileKotlin {
    compilerOptions.moduleName.set("notion-blog")
}

configurations.implementation {
    dependencies.withType<ExternalModuleDependency>().configureEach {
        if (group == "org.jetbrains.exposed" && name == "exposed-spring-boot4-starter") {
            exclude(group = "org.jetbrains.exposed", module = "exposed-dao")
        }
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation(libs.exposed.json)
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    runtimeOnly(libs.katex)

    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core")
    testImplementation(libs.embedded.postgres)
    testImplementation(libs.mockwebserver)
    testImplementation(project(path = ":platform:admin-login", configuration = "loginTestContracts"))
}

detekt {
    failOnSeverity.set(FailOnSeverity.Warning)
}

tasks.named<VerifyClasspath>("verifyRuntimeClasspath") {
    forbiddenModules.add(libs.exposed.dao.map { it.module.toString() })
    requiredModules.add(libs.exposed.json.map { it.toString() })
}

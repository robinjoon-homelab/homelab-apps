import dev.detekt.gradle.extensions.FailOnSeverity
import homelab.TEST_CONTRACT_MARKER
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    id("homelab.quality")
    `java-library`
}

kotlin {
    explicitApi()
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation {
        enabled.set(true)
        // Kotlin adds a blank line after the last declaration. Keep the checked-in dump at one final newline.
        legacyDump.legacyDumpTaskProvider.configure {
            val dump = dumpDir.get().file("${project.name}.api").asFile
            doLast { dump.writeText(dump.readText().trimEnd('\r', '\n') + "\n") }
        }
    }
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
    }
}

dependencies {
    api(platform(project(":platform:server-versions")))
    api("org.springframework.boot:spring-boot")
    api("org.springframework.security:spring-security-core")
    api("org.springframework.security:spring-security-crypto")
    api("org.springframework.security:spring-security-config")
    api("org.springframework.security:spring-security-web")
    implementation("org.springframework:spring-context")
    implementation("org.springframework.security:spring-security-oauth2-client")
    implementation("org.springframework.security:spring-security-oauth2-jose")
    compileOnly("jakarta.servlet:jakarta.servlet-api")

    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core")
    testImplementation("org.springframework.boot:spring-boot-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("org.springframework:spring-test")
    testImplementation("ch.qos.logback:logback-classic")
    testImplementation("jakarta.servlet:jakarta.servlet-api")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

detekt { failOnSeverity.set(FailOnSeverity.Warning) }

// Consumers inherit the HTTP contracts. Unit tests run only in this module.
val loginTestContracts by configurations.consumable("loginTestContracts")
val loginTestJar by tasks.registering(Jar::class) {
    archiveClassifier.set("test-contracts")
    manifest.attributes(TEST_CONTRACT_MARKER to "true")
    from(sourceSets.test.get().output) { include("homelab/admin/login/testing/**") }
}
artifacts { add(loginTestContracts.name, loginTestJar) }

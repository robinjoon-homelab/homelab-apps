plugins {
    kotlin("jvm")
    `java-library`
    id("org.jlleitschuh.gradle.ktlint")
}

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(25)
}

dependencies {
    api(platform("org.junit:junit-bom:6.0.3"))
    api("org.junit.jupiter:junit-jupiter-api")
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.1.3"))
    implementation("com.tngtech.archunit:archunit:1.5.1")
    implementation("org.assertj:assertj-core")

    // Only the rule fixtures need these framework types on their classpath.
    testImplementation("org.springframework.boot:spring-boot-autoconfigure")
    testImplementation("org.springframework:spring-jdbc")
    testImplementation("org.springframework:spring-web")
    testImplementation("jakarta.annotation:jakarta.annotation-api")
    testImplementation("org.slf4j:slf4j-api")
    testImplementation("org.flywaydb:flyway-core")
    testImplementation("org.jetbrains.exposed:exposed-jdbc:1.6.1")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

ktlint {
    version.set("1.8.0")
}

tasks.test {
    useJUnitPlatform()
}

plugins {
    kotlin("jvm")
    id("org.jlleitschuh.gradle.ktlint")
}

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(25)
}

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.1.3"))
    implementation("org.flywaydb:flyway-core")
    implementation("org.jetbrains.exposed:exposed-jdbc:1.6.1")
    implementation("io.zonky.test:embedded-postgres:2.2.3")
    runtimeOnly("org.postgresql:postgresql:42.7.15")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly(platform("io.zonky.test.postgres:embedded-postgres-binaries-bom:17.12.0"))
    runtimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-darwin-arm64v8")
    runtimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-linux-arm64v8")

    testImplementation("org.assertj:assertj-core")
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

ktlint {
    version.set("1.8.0")
}

tasks.test {
    useJUnitPlatform()
}

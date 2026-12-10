plugins {
    id("homelab.test-support")
}

dependencies {
    implementation(platform(libs.spring.boot.bom))
    implementation("org.flywaydb:flyway-core")
    implementation(libs.exposed.jdbc)
    implementation("io.zonky.test:embedded-postgres:2.2.3")
    runtimeOnly(libs.postgresql)
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly(platform("io.zonky.test.postgres:embedded-postgres-binaries-bom:17.12.0"))
    runtimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-darwin-arm64v8")
    runtimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-linux-arm64v8")

    testImplementation("org.assertj:assertj-core")
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

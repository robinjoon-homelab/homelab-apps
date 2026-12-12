plugins {
    id("homelab.test-support")
}

dependencies {
    implementation(platform(project(":platform:server-versions")))
    implementation("org.flywaydb:flyway-core")
    implementation(libs.exposed.jdbc)
    implementation(libs.embedded.postgres)
    runtimeOnly(libs.postgresql)
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly(platform(libs.postgres.binaries.bom))
    runtimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-darwin-arm64v8")
    runtimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-linux-arm64v8")

    testImplementation("org.assertj:assertj-core")
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

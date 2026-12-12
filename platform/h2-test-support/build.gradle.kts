plugins {
    id("homelab.test-support")
}

dependencies {
    implementation(platform(project(":platform:server-versions")))
    implementation("com.zaxxer:HikariCP")
    implementation("org.flywaydb:flyway-core")
    implementation(libs.exposed.jdbc)
    runtimeOnly("com.h2database:h2")

    testImplementation("org.assertj:assertj-core")
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

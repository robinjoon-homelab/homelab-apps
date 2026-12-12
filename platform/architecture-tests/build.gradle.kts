plugins {
    id("homelab.test-support")
    `java-library`
}

dependencies {
    api(platform(libs.junit.bom))
    api("org.junit.jupiter:junit-jupiter-api")
    implementation(platform(project(":platform:server-versions")))
    implementation(platform(libs.spring.modulith.bom))
    implementation(libs.spring.modulith.core)
    implementation(libs.archunit)
    implementation("org.assertj:assertj-core")

    // Only the rule fixtures need these framework types on their classpath.
    testImplementation("org.springframework.boot:spring-boot-autoconfigure")
    testImplementation("org.springframework:spring-jdbc")
    testImplementation("org.springframework:spring-web")
    testImplementation("jakarta.annotation:jakarta.annotation-api")
    testImplementation("org.slf4j:slf4j-api")
    testImplementation("org.flywaydb:flyway-core")
    testImplementation(libs.exposed.jdbc)
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

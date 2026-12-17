plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

// This disposable mock has no data source or login.
configurations.configureEach {
    exclude(group = "org.jetbrains.exposed")
    exclude(group = "org.postgresql")
    exclude(group = "org.flywaydb")
    exclude(module = "spring-boot-starter-flyway")
    exclude(module = "spring-boot-starter-security")
    exclude(module = "spring-boot-starter-security-test")
}

tasks.named("asciidoctor") {
    inputs.file("src/main/resources/agent-guide.txt")
}

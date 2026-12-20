plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

configurations.configureEach {
    exclude(module = "spring-boot-starter-security")
    exclude(module = "spring-boot-starter-security-test")
}

dependencies {
    testImplementation(libs.embedded.postgres)
}

tasks.named("asciidoctor") {
    inputs.file("src/main/resources/agent-guide.txt")
}

plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

dependencies {
    implementation(libs.mcp.core)
    implementation(libs.mcp.jackson)
    implementation(libs.spring.ai.mcp.webmvc)
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-client")

    testImplementation(libs.embedded.postgres)
    testImplementation(libs.mockwebserver)
}

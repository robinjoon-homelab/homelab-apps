plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

dependencies {
    implementation(libs.mcp.core)
    implementation(libs.mcp.jackson)
    implementation(libs.spring.ai.mcp.webmvc)
    testImplementation(libs.embedded.postgres)
}

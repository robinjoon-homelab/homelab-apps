import homelab.VerifyClasspath

plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

val designSystems = isolated.rootProject.projectDirectory.dir("platform/design-systems")

tasks.named("frontendCheck") {
    inputs.files(
        designSystems.asFileTree.matching {
            include("registry.json", "*/*/*.js", "*/*/*.css", "*/*/catalog.json", "*/*/tokens.json")
        },
    )
}

springBoot {
    mainClass.set("xyz.robinjoon.agentdocs.AgentDocsApplicationKt")
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-client")
    implementation(libs.aws.s3) {
        // S3AssetStore uses the synchronous S3Client with the Apache HTTP transport.
        exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
    }
    implementation(libs.json.schema.validator)
    implementation(libs.jsoup)
    implementation(libs.jtokkit)
    implementation(libs.mcp.core)
    implementation(libs.mcp.jackson)
    implementation(libs.spring.ai.mcp.webmvc)

    runtimeOnly("com.h2database:h2")
}

tasks.named<VerifyClasspath>("verifyRuntimeClasspath") {
    requiredModules.add(libs.mcp.core.map { "${it.module}:${it.versionConstraint.strictVersion}" })
    requiredModules.add(libs.mcp.jackson.map { "${it.module}:${it.versionConstraint.strictVersion}" })
    forbiddenModules.add("software.amazon.awssdk:netty-nio-client")
}

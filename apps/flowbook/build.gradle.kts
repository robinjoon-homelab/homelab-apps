import homelab.VerifyApplicationJar

plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

dependencies {
    implementation(libs.jsoup)
    implementation(libs.ph.css)
    implementation(libs.imageio.webp)
    implementation(libs.mcp.core)
    implementation(libs.mcp.jackson)
    implementation(libs.spring.ai.mcp.webmvc)
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-client")

    testImplementation(libs.embedded.postgres)
    testImplementation(libs.mockwebserver)
}

// 부품 모양의 허용 목록은 웹 빌드와 함께 쓰므로 앱 디렉터리에 원본 하나만 둔다. JAR에 그대로 들어갔는지도 함께 확인한다.
val allowedLook = fileTree(layout.projectDirectory) { include("look/allowed.json") }

tasks.processResources { from(allowedLook) }

tasks.withType<VerifyApplicationJar>().configureEach { resources.from(allowedLook) }

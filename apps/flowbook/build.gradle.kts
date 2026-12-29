import com.github.gradle.node.pnpm.task.PnpmTask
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
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")

    testImplementation(libs.embedded.postgres)
    testImplementation(libs.mockwebserver)
    testImplementation(project(path = ":platform:admin-login", configuration = "loginTestContracts"))
}

// 부품 모양의 허용 목록은 웹 빌드와 함께 쓰므로 앱 디렉터리에 원본 하나만 둔다. JAR에 그대로 들어갔는지도 함께 확인한다.
val allowedLook = fileTree(layout.projectDirectory) { include("look/allowed.json") }

tasks.processResources { from(allowedLook) }

tasks.withType<VerifyApplicationJar>().configureEach { resources.from(allowedLook) }

// 웹은 frontend/ 밖의 파일도 읽는다. 바뀌면 다시 검사하도록 입력으로 알린다. 서버 테스트가 남긴 실제 응답으로 웹의 읽기 코드도 시험한다.
tasks.named<PnpmTask>("frontendCheck") {
    val answers = layout.buildDirectory.dir("generated-snippets")
    dependsOn(tasks.test)
    inputs.dir("look")
    inputs.dir("src/main/resources/grammar")
    inputs.dir(answers)
    inputs.file(isolated.rootProject.projectDirectory.file("platform/thymeleaf-kit/src/main/resources/static/ui/tokens.css"))
    environment.put("VITE_NEED_SERVER_ANSWERS", "true")
}

// 관리 컨텍스트 설정도 일반 앱 리소스와 같은 클래스 경로에 둔다.
tasks.named<Jar>("bootJar") {
    exclude("META-INF/spring/*.imports")
    from("src/main/resources/META-INF/spring") {
        into("BOOT-INF/classes/META-INF/spring")
    }
}

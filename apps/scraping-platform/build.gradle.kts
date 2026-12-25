plugins {
    id("homelab.spring-app")
}

group = "com.example"

tasks.compileKotlin {
    // Preserve Kotlin metadata and internal JVM names from the original application JAR.
    compilerOptions.moduleName.set("kotlin-springboot-exposed-template")
}

dependencies {
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    runtimeOnly("com.h2database:h2")
    testImplementation(libs.embedded.postgres)
    testImplementation(project(path = ":platform:admin-login", configuration = "loginTestContracts"))
}

// 관리 컨텍스트 설정도 일반 앱 리소스와 같은 클래스 경로에 둔다.
tasks.named<Jar>("bootJar") {
    exclude("META-INF/spring/*.imports")
    from("src/main/resources/META-INF/spring") {
        into("BOOT-INF/classes/META-INF/spring")
    }
}

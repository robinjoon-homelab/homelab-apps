plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

configurations.configureEach {
    exclude(module = "spring-boot-starter-security")
    exclude(module = "spring-boot-starter-security-test")
}

dependencies {
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    testImplementation(libs.embedded.postgres)
}

tasks.test {
    inputs.file("src/docs/asciidoc/index.adoc")
}

// 관리 컨텍스트 설정도 일반 앱 리소스와 같은 클래스 경로에 둔다.
tasks.named<Jar>("bootJar") {
    exclude("META-INF/spring/*.imports")
    from("src/main/resources/META-INF/spring") {
        into("BOOT-INF/classes/META-INF/spring")
    }
}

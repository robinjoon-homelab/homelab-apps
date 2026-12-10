import dev.detekt.gradle.extensions.FailOnSeverity

plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

tasks.compileKotlin {
    compilerOptions.moduleName.set("notion-blog")
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation(libs.exposed.starter) {
        exclude(group = "org.jetbrains.exposed", module = "exposed-dao")
    }
    implementation(libs.exposed.json)
    runtimeOnly("org.webjars.npm:katex:0.17.0")

    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testImplementation("com.squareup.okhttp3:mockwebserver:5.5.0")
    testRuntimeOnly("com.h2database:h2")
}

detekt {
    failOnSeverity.set(FailOnSeverity.Warning)
}

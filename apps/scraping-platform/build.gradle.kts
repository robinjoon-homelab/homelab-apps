plugins {
    id("homelab.spring-app")
}

group = "com.example"

tasks.compileKotlin {
    // Preserve Kotlin metadata and internal JVM names from the original application JAR.
    compilerOptions.moduleName.set("kotlin-springboot-exposed-template")
}

dependencies {
    implementation(libs.exposed.starter)
    runtimeOnly("com.h2database:h2")
}

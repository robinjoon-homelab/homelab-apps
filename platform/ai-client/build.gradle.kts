import dev.detekt.gradle.extensions.FailOnSeverity

plugins {
    id("homelab.quality")
    `java-library`
}

kotlin { explicitApi() }

dependencies {
    implementation(platform(project(":platform:server-versions")))
    implementation(libs.spring.ai.openai)
    implementation(libs.spring.ai.client.chat)

    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core")
    testImplementation(libs.ai.mockwebserver)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

detekt { failOnSeverity.set(FailOnSeverity.Warning) }

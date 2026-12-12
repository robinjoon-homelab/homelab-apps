plugins {
    id("homelab.kotlin")
}

dependencies {
    compileOnly(libs.detekt.api)
    compileOnly(libs.detekt.metrics)
    testImplementation(libs.detekt.test)
    testImplementation(libs.detekt.metrics)
    testImplementation(libs.detekt.junit)
    testImplementation(platform(libs.junit.bom))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

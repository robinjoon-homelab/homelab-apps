plugins {
    id("homelab.kotlin")
}

val detektVersion = libs.versions.detekt.get()

dependencies {
    compileOnly("dev.detekt:detekt-api:$detektVersion")
    compileOnly("dev.detekt:detekt-metrics:$detektVersion")
    testImplementation("dev.detekt:detekt-test:$detektVersion")
    testImplementation("dev.detekt:detekt-metrics:$detektVersion")
    testImplementation("dev.detekt:detekt-test-junit:$detektVersion")
    testImplementation(platform(libs.junit.bom))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-client")

    testImplementation(libs.embedded.postgres)
    testImplementation(libs.mockwebserver)
}

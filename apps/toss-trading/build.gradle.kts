plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

dependencies {
    testImplementation(libs.embedded.postgres)
    testImplementation(libs.mockwebserver)
    testImplementation(project(path = ":platform:admin-login", configuration = "loginTestContracts"))
}

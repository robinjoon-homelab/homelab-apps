plugins {
    id("homelab.spring-app")
}

group = "homelab.samples"

dependencies {
    implementation(libs.exposed.starter)
    runtimeOnly("com.h2database:h2")
}

tasks.test {
    // An inherited connection must fail fast if the sample ever accepts external settings.
    environment("DB_URL", "jdbc:invalid:legacy")
    environment("SPRING_DATASOURCE_URL", "jdbc:invalid:datasource")
    environment("SPRING_DATASOURCE_HIKARI_JDBC_URL", "jdbc:invalid:pool")
    environment("SPRING_FLYWAY_URL", "jdbc:invalid:flyway")
    environment("SPRING_PROFILES_ACTIVE", "prod")
    environment("SERVER_ADDRESS", "0.0.0.0")
    environment("SERVER_PORT", "8080")
}

val localDocs =
    tasks.register<Sync>("localDocs") {
        from(tasks.named("asciidoctor"))
        into(layout.buildDirectory.dir("local-resources/static/docs"))
    }

tasks.bootRun {
    workingDir(layout.projectDirectory)
    dependsOn(localDocs)
    classpath(layout.buildDirectory.dir("local-resources"))
}

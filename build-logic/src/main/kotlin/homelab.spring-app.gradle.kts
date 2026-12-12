import homelab.Module
import org.asciidoctor.gradle.jvm.AsciidoctorTask

plugins {
    id("homelab.quality")
    kotlin("plugin.spring")
    id("org.springframework.boot")
    id("org.asciidoctor.jvm.convert")
}

version = "0.0.1-SNAPSHOT"

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
    }
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
val capabilities = extensions.getByType<Module>().capabilities
val snippetsDir = layout.buildDirectory.dir("generated-snippets")

dependencies {
    implementation(platform(project(":platform:server-versions")))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation(catalog.findLibrary("exposed-starter").get())
    implementation(catalog.findLibrary("exposed-java-time").get())
    runtimeOnly(catalog.findLibrary("postgresql").get())
    runtimeOnly("org.flywaydb:flyway-database-postgresql")

    testImplementation(project(":platform:architecture-tests"))
    testImplementation(catalog.findLibrary("archunit").get())
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-restdocs")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.restdocs:spring-restdocs-mockmvc")
    testImplementation(catalog.findLibrary("mockk").get())
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

for (capability in capabilities) {
    when (capability) {
        "thymeleaf-kit" -> {
            pluginManager.apply("homelab.thymeleaf")
        }

        "react-vite" -> {
            pluginManager.apply("homelab.react-vite")
        }

        "kotlin-cli" -> {
            val cli = "$path:cli"
            tasks.check { dependsOn("$cli:check") }
        }

        "postgres-test-support" -> {
            dependencies { testImplementation(project(":platform:postgres-test-support")) }
            tasks.test { dependsOn(":platform:postgres-test-support:test") }
        }

        else -> {
            error("Unknown capability '$capability' for $path")
        }
    }
}

val productionClasses =
    sourceSets.main
        .get()
        .output.classesDirs
tasks.test {
    dependsOn(":platform:architecture-tests:test")
    systemProperty("architecture.productionClasses", productionClasses.asPath)
    workingDir(projectDir)
    outputs.dir(snippetsDir)
    systemProperty("org.springframework.restdocs.outputDir", snippetsDir.get().asFile.absolutePath)
    val snippets = snippetsDir.get().asFile
    doFirst { snippets.deleteRecursively() }
}

asciidoctorj {
    setVersion(catalog.findVersion("asciidoctorj").get().requiredVersion)
    fatalWarnings(missingIncludes())
}

tasks.named<AsciidoctorTask>("asciidoctor") {
    dependsOn(tasks.test)
    inputs.dir(snippetsDir)
    setSourceDir(file("src/docs/asciidoc"))
    sources { include("index.adoc") }
    outputOptions { setSeparateOutputDirs(false) }
    setOutputDir(
        layout.buildDirectory
            .dir("docs/asciidoc")
            .get()
            .asFile,
    )
    attributes(mapOf("snippets" to snippetsDir.get().asFile.absolutePath))
}

tasks.bootJar {
    dependsOn(tasks.named("asciidoctor"))
    archiveFileName.set("application.jar")
    from(tasks.named("asciidoctor")) { into("BOOT-INF/classes/static/docs") }
}

tasks.jar { enabled = false }

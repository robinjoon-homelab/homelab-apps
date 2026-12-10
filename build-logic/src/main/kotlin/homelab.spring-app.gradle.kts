import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.FailOnSeverity
import org.asciidoctor.gradle.jvm.AsciidoctorTask
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    id("homelab.kotlin")
    kotlin("plugin.spring")
    id("org.springframework.boot")
    id("org.asciidoctor.jvm.convert")
    id("dev.detekt")
}

version = "0.0.1-SNAPSHOT"

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
    }
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
val capabilities = extensions.extraProperties["homelabCapabilities"] as Set<*>
val snippetsDir = layout.buildDirectory.dir("generated-snippets")
val detektConfig = rootProject.file("config/detekt/detekt.yml")
val detektTestConfig = rootProject.file("config/detekt/test.yml")

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    // Both production apps use this Tomcat patch above the Spring Boot BOM.
    constraints {
        val tomcat = catalog.findVersion("tomcat").get()
        listOf("core", "el", "jasper", "websocket").forEach {
            implementation("org.apache.tomcat.embed:tomcat-embed-$it:$tomcat")
        }
    }
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation(catalog.findLibrary("exposed-java-time").get())
    runtimeOnly(catalog.findLibrary("postgresql").get())
    runtimeOnly("org.flywaydb:flyway-database-postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-restdocs")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.restdocs:spring-restdocs-mockmvc")
    testImplementation(catalog.findLibrary("mockk").get())
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    detektPlugins(project(":platform:quality-rules"))
}

for (capability in capabilities) {
    when (capability) {
        "thymeleaf-kit" -> pluginManager.apply("homelab.thymeleaf")
        "architecture-tests" -> {
            dependencies {
                testImplementation(project(":platform:architecture-tests"))
                testImplementation(catalog.findLibrary("archunit").get())
            }
            tasks.test {
                dependsOn(":platform:architecture-tests:test")
                systemProperty("architecture.productionClasses", sourceSets.main.get().output.classesDirs.asPath)
            }
        }
        "postgres-test-support" -> {
            dependencies { testImplementation(project(":platform:postgres-test-support")) }
            tasks.test { dependsOn(":platform:postgres-test-support:test") }
        }
        else -> error("Unknown capability '$capability' for $path")
    }
}

detekt {
    toolVersion.set(catalog.findVersion("detekt").get().requiredVersion)
    config.setFrom(detektConfig)
    buildUponDefaultConfig.set(false)
    ignoreFailures.set(false)
    failOnSeverity.set(FailOnSeverity.Error)
}

tasks.withType<Detekt>().configureEach {
    baseline.unset()
    baseline.unsetConvention()
}

tasks.named<Detekt>("detektTest") {
    config.setFrom(detektConfig, detektTestConfig)
    classpath.setFrom(configurations.testCompileClasspath, sourceSets.main.get().output, sourceSets.test.get().output)
    friendPaths.setFrom(sourceSets.main.get().output.classesDirs)
}

tasks.named<Detekt>("detekt") {
    setSource(files())
    dependsOn("detektMain", "detektTest")
}

tasks.test {
    dependsOn("detektMain", "detektTest", ":platform:quality-rules:test")
    workingDir(projectDir)
    outputs.dir(snippetsDir)
    systemProperty("org.springframework.restdocs.outputDir", snippetsDir.get().asFile.absolutePath)
    doFirst { snippetsDir.get().asFile.deleteRecursively() }
}

asciidoctorj {
    setVersion("3.0.1")
    fatalWarnings(missingIncludes())
}

tasks.named<AsciidoctorTask>("asciidoctor") {
    dependsOn(tasks.test)
    inputs.dir(snippetsDir)
    setSourceDir(file("src/docs/asciidoc"))
    sources { include("index.adoc") }
    outputOptions { setSeparateOutputDirs(false) }
    setOutputDir(layout.buildDirectory.dir("docs/asciidoc").get().asFile)
    attributes(mapOf("snippets" to snippetsDir.get().asFile.absolutePath))
}

tasks.bootJar {
    dependsOn(tasks.named("asciidoctor"))
    archiveFileName.set("application.jar")
    from(tasks.named("asciidoctor")) { into("BOOT-INF/classes/static/docs") }
}

tasks.jar { enabled = false }

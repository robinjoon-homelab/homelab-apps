import homelab.Module
import homelab.Role
import homelab.VerifyArchitecture
import org.springframework.boot.gradle.plugin.ResolveMainClassName

plugins {
    id("homelab.quality")
    kotlin("plugin.spring")
    id("org.springframework.boot")
}

version = "0.0.1-SNAPSHOT"

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
    }
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
val module = extensions.getByType<Module>()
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

for (capability in module.capabilities) {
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

        else -> {
            val feature = ":platform:$capability"
            when (module.platformFeatures.getValue(capability)) {
                Role.TEST_SUPPORT -> {
                    dependencies { testImplementation(project(feature)) }
                    tasks.test { dependsOn("$feature:test") }
                }

                Role.LIBRARY -> {
                    dependencies { implementation(project(feature)) }
                    tasks.check { dependsOn("$feature:check") }
                }

                else -> {
                    error("Unknown capability '$capability' for $path")
                }
            }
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

// Run the renderer outside Gradle so its JRuby runtime never enters the server classpath.
val asciidoctorCli by configurations.creating { isCanBeConsumed = false }
dependencies { asciidoctorCli(catalog.findLibrary("asciidoctor-cli").get()) }

val asciidoctor =
    tasks.register<JavaExec>("asciidoctor") {
        val source = layout.projectDirectory.dir("src/docs/asciidoc")
        val output =
            layout.buildDirectory
                .dir("docs/asciidoc")
                .get()
                .asFile
        dependsOn(tasks.test)
        inputs.dir(source)
        inputs.dir(snippetsDir)
        outputs.dir(output)
        classpath(asciidoctorCli)
        mainClass.set("org.asciidoctor.cli.jruby.AsciidoctorInvoker")
        // Keep the previous empty default language while allowing :lang: in the source.
        args(
            "--failure-level",
            "ERROR",
            "-a",
            "lang=@",
            "-a",
            "snippets=${snippetsDir.get().asFile.absolutePath}",
            "-a",
            "revnumber=${project.version}",
            "-D",
            output.absolutePath,
            source.file("index.adoc").asFile.absolutePath,
        )
        doFirst { output.deleteRecursively() }
        doLast {
            require(output.resolve("index.html").length() > 0) { "Missing REST Docs index.html" }
        }
    }

val verifyArchitecture =
    tasks.register<VerifyArchitecture>("verifyArchitecture") {
        results.from(
            tasks.test.map {
                it.reports.junitXml.outputLocation
                    .get()
            },
        )
        dependsOn(tasks.test)
    }
tasks.check { dependsOn(verifyArchitecture) }

// Boot 4.1 checks which output directories exist while wiring its default provider.
// Keep Boot's discovery task and read its result only after compilation.
val resolvedMainClass =
    tasks
        .named<ResolveMainClassName>("resolveMainClassName")
        .flatMap { it.outputFile }
        .map { file ->
            file.asFile.readText().also { require(it.isNotBlank()) { "No main class found. Set springBoot.mainClass." } }
        }

tasks.bootRun { mainClass.convention(resolvedMainClass) }
tasks.bootJar {
    val startClass = providers.provider { manifest.attributes["Start-Class"] as? String }
    mainClass.convention(startClass.orElse(resolvedMainClass))
    dependsOn(verifyArchitecture)
    archiveFileName.set("application.jar")
    from(asciidoctor) { into("BOOT-INF/classes/static/docs") }
}

tasks.jar { enabled = false }

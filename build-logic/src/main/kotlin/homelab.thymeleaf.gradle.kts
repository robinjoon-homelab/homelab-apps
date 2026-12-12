import com.github.gradle.node.pnpm.task.PnpmInstallTask
import com.github.gradle.node.pnpm.task.PnpmTask

plugins {
    kotlin("jvm")
    id("homelab.node")
}

val kit = isolated.rootProject.projectDirectory.dir("platform/thymeleaf-kit")
val uiWorkspace = layout.buildDirectory.dir("ui-tools")
val renderedUi = layout.buildDirectory.dir("rendered-ui")
val appResources = layout.projectDirectory.dir("src/main/resources")
val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

val kitTests by configurations.creating { isCanBeConsumed = false }
val kitAssets by configurations.creating { isCanBeConsumed = false }

// The tests import the rendering helpers and also discover the kit's own suites at runtime.
configurations.testCompileClasspath { extendsFrom(kitTests) }

dependencies {
    kitTests(project(path = ":platform:thymeleaf-kit", configuration = "uiTestClasses"))
    kitAssets(project(path = ":platform:thymeleaf-kit", configuration = "uiResources"))
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    testImplementation(catalog.findLibrary("jsoup").get())
}

tasks.processResources {
    from(kitAssets) { include("static/ui/**", "templates/ui/**", "templates/error/**") }
}
// Keep the generated package out of PnpmInstallTask's configuration-time file probes.
tasks.withType<PnpmTask>().configureEach { workingDir.set(uiWorkspace) }

// The install owns node_modules. Sync only the source subtrees so a deleted input vanishes on the next run.
val prepareUiPackage =
    tasks.register<Copy>("prepareUiPackage") {
        from(kit) { include("package.json", "pnpm-lock.yaml") }
        into(uiWorkspace)
    }
val prepareUiConfig =
    tasks.register<Sync>("prepareUiConfig") {
        from(kit.dir("config/ui"))
        into(uiWorkspace.map { it.dir("config/ui") })
    }
val prepareUiSources =
    tasks.register<Sync>("prepareUiSources") {
        from(kit.dir("src")) { include("main/resources/static/ui/**", "test/ui/**") }
        from(appResources.dir("static")) { into("main/resources/static") }
        into(uiWorkspace.map { it.dir("src") })
        duplicatesStrategy = DuplicatesStrategy.FAIL
    }
tasks.named("pnpmSetup") { dependsOn(prepareUiPackage) }

val installUiDependencies =
    tasks.register<PnpmTask>("installUiDependencies") {
        dependsOn(prepareUiPackage, ":verifyUiTools")
        pnpmCommand.set(listOf("install"))
        args.set(listOf("--frozen-lockfile"))
        inputs.file(uiWorkspace.map { it.file("package.json") })
        inputs.file(uiWorkspace.map { it.file("pnpm-lock.yaml") })
        outputs.dir(uiWorkspace.map { it.dir("node_modules") })
    }

// The plugin's pnpm_* commands depend on pnpmInstall. Keep that entry point with a single installer.
tasks.named<PnpmInstallTask>("pnpmInstall") {
    dependsOn(installUiDependencies)
    enabled = false
}

val uiLint =
    tasks.register<PnpmTask>("uiLint") {
        dependsOn(installUiDependencies, prepareUiConfig, prepareUiSources)
        args.set(listOf("check"))
    }

// The explicit format command edits the originals. uiCheck only reads them.
tasks.register<PnpmTask>("pnpm_format") {
    dependsOn(installUiDependencies)
    args.set(
        listOf(
            "exec",
            "prettier",
            "--config",
            kit.file("config/ui/prettier.json").asFile.path,
            "--write",
            "${kit.dir("src/main/resources/static").asFile}/**/*.{js,css}",
            "${appResources.dir("static").asFile}/**/*.{js,css}",
            "${kit.dir("config/ui").asFile}/*.mjs",
            "${kit.dir("src/test/ui").asFile}/*.mjs",
        ),
    )
}

tasks.test {
    dependsOn(":platform:thymeleaf-kit:check")
    testClassesDirs += kitTests
    classpath += kitTests
    // Include files read directly by the manifest and template tests in Gradle's up-to-date checks.
    inputs.files(kit.asFileTree.matching { include("package.json", "pnpm-lock.yaml", "config/ui/**", "src/test/ui/**") })
    inputs.files(
        layout.projectDirectory.asFileTree.matching { include("package.json", "pnpm-lock.yaml", "config/ui/**", "src/test/ui/**") },
    )
    systemProperty("ui.kitRoot", kit.asFile.absolutePath)
    systemProperty("ui.renderedOutput", renderedUi.get().asFile.absolutePath)
    outputs.dir(renderedUi)
    val output = renderedUi.get().asFile
    doFirst { output.deleteRecursively() }
}

val uiHtmlCheck =
    tasks.register<PnpmTask>("uiHtmlCheck") {
        dependsOn(installUiDependencies, prepareUiConfig, tasks.test)
        args.set(listOf("exec", "html-validate", "--config", "config/ui/htmlvalidate.json", "${renderedUi.get().asFile}/**/*.html"))
        val rendered = renderedUi.get().asFile
        doFirst {
            check(rendered.walkTopDown().any { it.isFile && it.extension == "html" }) {
                "No rendered UI pages to validate."
            }
        }
    }
val uiCheck = tasks.register("uiCheck") { dependsOn(uiLint, uiHtmlCheck) }
tasks.check { dependsOn(uiCheck) }

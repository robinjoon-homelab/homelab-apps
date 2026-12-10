import com.github.gradle.node.pnpm.task.PnpmInstallTask
import com.github.gradle.node.pnpm.task.PnpmTask
import org.jlleitschuh.gradle.ktlint.tasks.KtLintCheckTask
import java.util.Properties

plugins {
    kotlin("jvm")
    id("com.github.node-gradle.node")
}

val kit = rootProject.layout.projectDirectory.dir("platform/thymeleaf-kit")
val uiWorkspace = layout.buildDirectory.dir("ui-tools")
val renderedUi = layout.buildDirectory.dir("rendered-ui")
val appResources = layout.projectDirectory.dir("src/main/resources")
val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    testImplementation(catalog.findLibrary("jsoup").get())
}

val kitResources = objects.sourceDirectorySet("thymeleafKitResources", "Thymeleaf kit resources").apply {
    srcDir(kit.dir("src/main/resources"))
    include("static/ui/**", "templates/ui/**", "templates/error/**")
}
sourceSets.main { resources.source(kitResources) }
kotlin.sourceSets.test { kotlin.srcDir(kit.dir("src/test/kotlin")) }

pluginManager.withPlugin("org.jlleitschuh.gradle.ktlint") {
    tasks.named("ktlintFormat") { dependsOn(":platform:thymeleaf-kit:ktlintFormat") }
    val kitSources = kit.dir("src/test/kotlin").asFile.toPath()
    tasks.withType<KtLintCheckTask>().configureEach {
        exclude { it.file.toPath().startsWith(kitSources) }
        dependsOn(":platform:thymeleaf-kit:ktlintCheck")
    }
}

val versions = Properties().apply { kit.file("config/ui/tool-versions.properties").asFile.inputStream().use(::load) }
node {
    version.set(versions.getProperty("node"))
    pnpmVersion.set(versions.getProperty("pnpm"))
    download.set(true)
    nodeProjectDir.set(uiWorkspace)
}

// The install owns node_modules. Sync only the source subtrees so a deleted input vanishes on the next run.
val prepareUiPackage = tasks.register("prepareUiPackage") {
    val names = listOf("package.json", "pnpm-lock.yaml")
    inputs.files(names.map { kit.file(it) })
    outputs.files(names.map { uiWorkspace.get().file(it) })
    doLast {
        val destination = uiWorkspace.get().asFile
        destination.mkdirs()
        names.forEach { kit.file(it).asFile.copyTo(destination.resolve(it), overwrite = true) }
    }
}
val prepareUiConfig = tasks.register<Sync>("prepareUiConfig") {
    from(kit.dir("config/ui"))
    into(uiWorkspace.map { it.dir("config/ui") })
}
val prepareUiSources = tasks.register<Sync>("prepareUiSources") {
    from(kit.dir("src")) { include("main/resources/static/ui/**", "test/ui/**") }
    from(appResources.dir("static")) { into("main/resources/static") }
    into(uiWorkspace.map { it.dir("src") })
    duplicatesStrategy = DuplicatesStrategy.FAIL
}
tasks.named("pnpmSetup") { dependsOn(prepareUiPackage) }
tasks.named<PnpmInstallTask>("pnpmInstall") {
    dependsOn(prepareUiPackage)
    inputs.file(kit.file("pnpm-lock.yaml"))
    args.set(listOf("--frozen-lockfile"))
}

val uiLint = tasks.register<PnpmTask>("uiLint") {
    dependsOn("pnpmInstall", prepareUiConfig, prepareUiSources)
    args.set(listOf("check"))
}

// The explicit format command edits the originals. uiCheck only reads them.
tasks.register<PnpmTask>("pnpm_format") {
    dependsOn("pnpmInstall")
    args.set(
        listOf(
            "exec", "prettier", "--config", kit.file("config/ui/prettier.json").asFile.path, "--write",
            "${kit.dir("src/main/resources/static").asFile}/**/*.{js,css}",
            "${appResources.dir("static").asFile}/**/*.{js,css}",
            "${kit.dir("config/ui").asFile}/*.mjs", "${kit.dir("src/test/ui").asFile}/*.mjs",
        ),
    )
}

tasks.test {
    // Include files read directly by the manifest and template tests in Gradle's up-to-date checks.
    inputs.files(kit.asFileTree.matching { include("package.json", "pnpm-lock.yaml", "config/ui/**", "src/test/ui/**") })
    inputs.files(layout.projectDirectory.asFileTree.matching { include("package.json", "pnpm-lock.yaml", "config/ui/**", "src/test/ui/**") })
    systemProperty("ui.kitRoot", kit.asFile.absolutePath)
    systemProperty("ui.renderedOutput", renderedUi.get().asFile.absolutePath)
    outputs.dir(renderedUi)
    doFirst { delete(renderedUi) }
}

val uiHtmlCheck = tasks.register<PnpmTask>("uiHtmlCheck") {
    dependsOn("pnpmInstall", prepareUiConfig, tasks.test)
    args.set(listOf("exec", "html-validate", "--config", "config/ui/htmlvalidate.json", "${renderedUi.get().asFile}/**/*.html"))
    doFirst {
        check(renderedUi.get().asFile.walkTopDown().any { it.isFile && it.extension == "html" }) {
            "No rendered UI pages to validate."
        }
    }
}
val uiCheck = tasks.register("uiCheck") { dependsOn(uiLint, uiHtmlCheck) }
tasks.check { dependsOn(uiCheck) }

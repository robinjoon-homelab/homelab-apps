package homelab

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileTree
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.Tar
import org.gradle.api.tasks.bundling.Zip
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.language.jvm.tasks.ProcessResources
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.jar.JarFile
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

internal fun Project.verifyPackaging(module: Module) {
    val jar = tasks.named<Jar>(if (module.spring) "bootJar" else "jar")
    val main = extensions.getByType<SourceSetContainer>().getByName("main")
    val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
    val runtime = configurations.getByName("runtimeClasspath")
    val kit = configurations.findByName("kitAssets")
    val design = DesignResources.forModule(module)
    val designFiles = design?.sources(this)
    if (design != null && designFiles != null) {
        tasks.named<ProcessResources>("processResources") {
            from(designFiles) { into(design.destination) }
        }
    }
    val verify =
        tasks.register<VerifyApplicationJar>("verifyApplicationJar") {
            archive.set(jar.flatMap { it.archiveFile })
            classes.from(main.output.classesDirs)
            resources.from(layout.projectDirectory.dir("src/main/resources"))
            if (design != null && designFiles != null) {
                designResources.from(designFiles)
                designPath.set(design.destination)
            }
            if (module.spring) {
                libraries.from(runtime)
                bootVersion.set(catalog.findVersion("spring-boot").get().requiredVersion)
                docs.from(layout.buildDirectory.dir("docs/asciidoc"))
                if ("react-vite" in module.capabilities) frontend.from(layout.projectDirectory.dir("frontend/dist"))
                if (kit != null) resources.from(kit)
            }
        }
    jar.configure {
        dependsOn("verifyRuntimeClasspath")
        finalizedBy(verify)
    }
    tasks.named("check") { dependsOn(verify) }
    if (module.role == Role.CLI) verifyDistributions(runtime + files(jar))
}

private fun Project.verifyDistributions(libraries: org.gradle.api.file.FileCollection) {
    val scripts = tasks.named("startScripts")
    val install = tasks.named<Sync>("installDist")
    val zip = tasks.named<Zip>("distZip")
    val tar = tasks.named<Tar>("distTar")
    val layouts =
        mapOf(
            install to files(install).asFileTree,
            zip to zipTree(zip.flatMap { it.archiveFile }),
            tar to tarTree(tar.flatMap { it.archiveFile }),
        )
    for ((producer, contents) in layouts) {
        val verify =
            tasks.register<VerifyDistribution>("verify${producer.name.replaceFirstChar(Char::uppercaseChar)}") {
                expectedLibraries.from(libraries)
                launchers.from(scripts)
                distribution.from(contents)
                nested.set(producer != install)
                dependsOn(producer)
            }
        producer.configure { finalizedBy(verify) }
        if (producer == install) tasks.named("check") { dependsOn(verify) }
    }
}

abstract class VerifyApplicationJar : DefaultTask() {
    @get:InputFile abstract val archive: RegularFileProperty

    @get:Optional @get:Input
    abstract val bootVersion: Property<String>

    @get:InputFiles abstract val classes: ConfigurableFileCollection

    @get:InputFiles abstract val resources: ConfigurableFileCollection

    @get:InputFiles abstract val designResources: ConfigurableFileCollection

    @get:Optional @get:Input
    abstract val designPath: Property<String>

    @get:InputFiles abstract val libraries: ConfigurableFileCollection

    @get:InputFiles abstract val frontend: ConfigurableFileCollection

    @get:InputFiles abstract val docs: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val expected = mutableMapOf<String, String>()
        val root = if (bootVersion.isPresent) "BOOT-INF/classes/" else ""
        expected.addTree(classes.asFileTree, root)
        expected.addTree(resources.asFileTree, root)
        if (designPath.isPresent) expected.addTree(designResources.asFileTree, root + designPath.get())
        if (bootVersion.isPresent) {
            expected.addTree(docs.asFileTree, root + "static/docs/")
            expected.addTree(frontend.asFileTree, root + "static/")
            expected.addBootLibraries()
            expected.addLoader()
        }
        ZipFile(archive.get().asFile).use { zip ->
            for (entry in zip.entries()) {
                if (!entry.isDirectory && !generated(entry.name)) {
                    val hash = zip.getInputStream(entry).sha256()
                    require(expected.remove(entry.name) == hash) { "$path unexpected or changed entry ${entry.name}" }
                }
            }
        }
        require(expected.isEmpty()) { "$path missing entries ${expected.keys.take(5)}" }
    }

    private fun generated(name: String): Boolean =
        name == "META-INF/MANIFEST.MF" || (
            bootVersion.isPresent && (
                name == "BOOT-INF/classpath.idx" || name == "BOOT-INF/layers.idx"
            )
        )

    private fun MutableMap<String, String>.addLoader() {
        val loader = VerifyApplicationJar::class.java.classLoader.getResourceAsStream("META-INF/loader/spring-boot-loader.jar")
        ZipInputStream(requireNotNull(loader)).use { zip ->
            for (entry in generateSequence { zip.nextEntry }) {
                if (entry.name.endsWith(".class") || (entry.name.startsWith("META-INF/services/") && !entry.isDirectory)) {
                    put(entry.name, zip.readBytes().inputStream().sha256())
                }
            }
        }
    }

    private fun MutableMap<String, String>.addBootLibraries() {
        for (jar in libraries.files) {
            val type = JarFile(jar).use {
                it.requireProductionArtifact(path)
                it.manifest?.mainAttributes?.getValue("Spring-Boot-Jar-Type")
            }
            if (type != "dependencies-starter") put("BOOT-INF/lib/${jar.name}", jar.inputStream().sha256())
        }
        // The Boot plugin embeds its own tools JAR outside runtimeClasspath.
        val tools =
            requireNotNull(
                VerifyApplicationJar::class.java.classLoader.getResourceAsStream("META-INF/jarmode/spring-boot-jarmode-tools.jar"),
            )
        put("BOOT-INF/lib/spring-boot-jarmode-tools-${bootVersion.get()}.jar", tools.sha256())
    }
}

abstract class VerifyDistribution : DefaultTask() {
    @get:InputFiles abstract val expectedLibraries: ConfigurableFileCollection

    @get:InputFiles abstract val launchers: ConfigurableFileCollection

    @get:InputFiles abstract val distribution: ConfigurableFileCollection

    @get:Input abstract val nested: Property<Boolean>

    @TaskAction
    fun verify() {
        val expected = mutableMapOf<String, String>()
        expected.addTree(launchers.asFileTree, "bin/")
        for (lib in expectedLibraries) expected["lib/${lib.name}"] = lib.inputStream().sha256()
        val packaged = nested.get()
        distribution.asFileTree.visit {
            if (!isDirectory) {
                val entry = if (packaged) path.substringAfter('/') else path
                require(expected.remove(entry) == file.inputStream().sha256()) {
                    "${this@VerifyDistribution.path} unexpected or changed entry $entry"
                }
            }
        }
        require(expected.isEmpty()) { "$path missing entries ${expected.keys.take(5)}" }
    }
}

private fun MutableMap<String, String>.addTree(
    tree: FileTree,
    prefix: String,
) {
    tree.visit {
        if (!isDirectory) {
            require(put(prefix + path, file.inputStream().sha256()) == null) { "Duplicate input: $prefix$path" }
        }
    }
}

private fun InputStream.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(this, digest).use { it.transferTo(java.io.OutputStream.nullOutputStream()) }
    return java.util.HexFormat
        .of()
        .formatHex(digest.digest())
}

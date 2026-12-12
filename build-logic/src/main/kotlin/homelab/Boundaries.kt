package homelab

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.FileCollectionDependency
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.gradle.language.jvm.tasks.ProcessResources
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.springframework.boot.gradle.tasks.bundling.BootJar
import java.util.jar.JarFile

internal fun Project.enforceBoundaries(modules: Map<String, Module>) {
    val policy = DependencyPolicy(path, modules, isolated.rootProject.projectDirectory.asFile.canonicalFile)
    configurations.configureEach {
        val scope = name
        if (scope.endsWith("TestContracts")) attributes.attribute(testContractVariant, scope)
        dependencies.withType<ProjectDependency>().all { policy.project(scope, path, targetConfiguration) }
        dependencies.withType<FileCollectionDependency>().all {
            val file = files.files.firstOrNull() ?: error("Forbidden file collection: ${policy.source} [$scope]")
            error(policy.forbiddenFile(scope, file))
        }
        // Tool configurations and dependency substitutions can also introduce project edges.
        incoming.afterResolve {
            val root = resolutionResult.rootComponent.get()
            resolutionResult.allComponents {
                if (id == root.id) return@allComponents
                policy.component(scope, id)
                // An inherited edge can select both the normal and the test variant of the same component.
                val project = id as? ProjectComponentIdentifier ?: return@allComponents
                for (variant in variants) {
                    val contract = variant.attributes.getAttribute(testContractVariant) ?: continue
                    policy.project(scope, project.projectPath, contract)
                }
            }
        }
    }
    pluginManager.withPlugin("java") {
        val sets = extensions.getByType<SourceSetContainer>()
        for (set in listOf(sets.getByName("main"), sets.getByName("test"))) {
            verifySources(set, policy)
            verifyClasspaths(set, policy)
        }
    }
}

private fun Project.verifySources(
    set: SourceSet,
    policy: DependencyPolicy,
) {
    val files = objects.fileCollection().from(set.allSource)
    val scope = set.name
    val sources =
        tasks.register(set.getTaskName("verify", "Sources")) {
            inputs.files(files)
            inputs.property("paths", files.elements.map { paths -> paths.map { it.asFile.canonicalPath } })
            doLast { inputs.files.forEach { policy.sourceFile(scope, it) } }
        }
    tasks.named(set.processResourcesTaskName, ProcessResources::class.java) {
        dependsOn(sources)
        doFirst { (this as ProcessResources).source.forEach { policy.sourceFile(name, it) } }
    }
    tasks.named("check") { dependsOn(sources) }
}

private fun Project.verifyClasspaths(
    set: SourceSet,
    policy: DependencyPolicy,
) {
    val test = set.name == "test"
    val sets = extensions.getByType<SourceSetContainer>()
    val compile = configurations.getByName(set.compileClasspathConfigurationName)
    val runtime = configurations.getByName(set.runtimeClasspathConfigurationName)
    val compileCheck = verifyConfiguration(compile, policy, test)
    val runtimeCheck = verifyConfiguration(runtime, policy, test)
    val outputs = sets.getByName("main").output
    val compilePath = if (test) compile + outputs else compile
    val runtimePath = if (test) runtime + outputs + set.output else runtime + outputs
    val sources = set.getTaskName("verify", "Sources")
    val javaPath = compilePath + set.output.classesDirs
    tasks.named(set.compileJavaTaskName, JavaCompile::class.java) {
        dependsOn(compileCheck, sources)
        doFirst {
            val task = this as JavaCompile
            task.source.forEach { policy.sourceFile(name, it) }
            policy.verifyFiles(name, task.classpath, javaPath)
        }
    }
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        verifyKotlin(set, policy, compilePath)
    }
    if (test) {
        tasks.withType<Test>().configureEach {
            dependsOn(runtimeCheck)
            val kit = configurations.findByName("kitTests")
            val allowed = if (kit == null) runtimePath else runtimePath + kit
            doFirst { policy.verifyFiles(name, (this as Test).classpath, allowed) }
        }
    } else {
        verifyRuntime(policy, runtimePath)
    }
    tasks.named("check") { dependsOn(compileCheck, runtimeCheck) }
}

private fun Project.verifyKotlin(
    set: SourceSet,
    policy: DependencyPolicy,
    allowed: FileCollection,
) {
    tasks.withType<KotlinCompile>().configureEach {
        if (name == set.getCompileTaskName("kotlin")) {
            dependsOn(set.getTaskName("verify", "Sources"), set.getTaskName("verify", "CompileClasspath"))
            doFirst {
                val task = this as KotlinCompile
                task.sources.forEach { policy.sourceFile(name, it) }
                policy.verifyFiles(name, task.libraries, allowed)
            }
        }
    }
}

private fun Project.verifyRuntime(
    policy: DependencyPolicy,
    allowed: FileCollection,
) {
    tasks.withType<JavaExec>().configureEach {
        if (name == "bootRun" || name == "run") {
            dependsOn("verifyRuntimeClasspath")
            doFirst { policy.verifyFiles(name, (this as JavaExec).classpath, allowed) }
        }
    }
    tasks.withType<BootJar>().configureEach {
        dependsOn("verifyRuntimeClasspath")
        doFirst { policy.verifyFiles(name, requireNotNull((this as BootJar).classpath), allowed) }
    }
}

private fun DependencyPolicy.verifyFiles(
    scope: String,
    actual: FileCollection,
    allowed: FileCollection,
) {
    val expected = allowed.files.map { it.canonicalFile }.toSet()
    for (file in actual) require(file.canonicalFile in expected) { forbiddenFile(scope, file) }
}

private fun Project.verifyConfiguration(
    config: Configuration,
    policy: DependencyPolicy,
    test: Boolean,
) = tasks.register<VerifyClasspath>("verify${config.name.replaceFirstChar(Char::uppercaseChar)}") {
    val scope = config.name
    if (!test) productionArtifacts.from(config)
    val artifacts = config.incoming.artifacts.resolvedArtifacts
    components.set(
        artifacts.map { resolved ->
            resolved.associate {
                val id = it.id.componentIdentifier
                policy.artifact(scope, id, it.file)
                it.file.canonicalPath to id.displayName
            }
        },
    )
    files.set(config.elements.map { locations -> locations.map { it.asFile.canonicalPath } })
}

abstract class VerifyClasspath : org.gradle.api.DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val productionArtifacts: ConfigurableFileCollection

    @get:Input abstract val components: MapProperty<String, String>

    @get:Input abstract val requiredModules: ListProperty<String>

    @get:Input abstract val forbiddenModules: ListProperty<String>

    @get:Input abstract val files: ListProperty<String>

    @TaskAction
    fun verify() {
        val known = components.get()
        require(known.keys == files.get().toSet()) { "$path files do not match resolved artifacts" }
        for (file in productionArtifacts) {
            if (file.isFile && file.extension == "jar") JarFile(file).use { it.requireProductionArtifact(path) }
        }
        for (module in requiredModules.get()) {
            require(module in known.values) { "$path requires $module" }
        }
        for (module in forbiddenModules.get()) {
            require(known.values.none { it.startsWith("$module:") }) { "$path excludes $module" }
        }
    }
}

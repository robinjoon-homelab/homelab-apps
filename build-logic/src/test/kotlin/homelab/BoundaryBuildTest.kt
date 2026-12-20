package homelab

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.util.jar.Attributes
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

class BoundaryBuildTest {
    @TempDir lateinit var root: File

    @BeforeEach
    fun createBuild() {
        write("gradle/libs.versions.toml", File(System.getProperty("homelab.catalog")).readText())
        write(
            "delivery/apps.json",
            """
            {
              "one":{"capabilities":["kotlin-cli","thymeleaf-kit"],"imageRepository":"apps/one","javaImageVersion":"25"},
              "two":{"capabilities":[],"imageRepository":"apps/two","javaImageVersion":"25"}
            }
        """,
        )
        write(
            "settings.gradle",
            """
            import homelab.Role
            plugins { id 'homelab.settings' }
            rootProject.name = 'fixture'
            dependencyResolutionManagement { repositories { maven { url = uri('maven') } } }
            homelab {
                platform('server-versions', Role.VERSIONS)
                platform('ai-client', Role.LIBRARY)
                platform('admin-login', Role.LIBRARY)
                platform('quality-rules', Role.RULES)
                platform('architecture-tests', Role.TEST_SUPPORT)
                platform('thymeleaf-kit', Role.UI)
                sample('architecture', 'thymeleaf-kit')
            }
        """,
        )
        write("build.gradle", "plugins { id 'base' }")
        for (module in listOf("apps/one", "apps/two", "samples/architecture")) {
            write("$module/build.gradle.kts", """plugins { id("homelab.spring-app") }""")
        }
        write("apps/one/cli/build.gradle.kts", """plugins { id("homelab.quality"); application }""")
        for (name in listOf("ai-client", "admin-login")) {
            write("platform/$name/build.gradle.kts", """plugins { id("homelab.quality"); `java-library` }""")
        }
        write("platform/quality-rules/build.gradle.kts", """plugins { id("homelab.kotlin") }""")
        for (name in listOf("architecture-tests", "thymeleaf-kit")) {
            write("platform/$name/build.gradle.kts", """plugins { id("homelab.test-support") }""")
        }
        append("platform/thymeleaf-kit", """configurations.consumable("uiTestClasses")""")
        write(
            "platform/server-versions/build.gradle.kts",
            """
            plugins { `java-platform` }
            dependencies { constraints { api("fixture:shared:7") } }
        """,
        )
    }

    @Test
    fun `a version constraint selects a local module and test support stays off production`() {
        publish("shared", "7")
        append("apps/one", """dependencies { implementation("fixture:shared") }""")
        addGraphProbe("apps/one")
        val run = runner(":apps:one:inspectGraph", ":samples:architecture:verifySources", ":apps:one:verifySources").build()
        val production = run.output.lines().filter { it.startsWith("MAIN ") }
        val tests = run.output.lines().filter { it.startsWith("TEST ") }
        assertTrue("MAIN fixture:shared:7" in production, run.output)
        assertFalse("MAIN :platform:architecture-tests" in production)
        assertTrue("TEST :platform:architecture-tests" in tests, run.output)
        assertFalse("MAIN :platform:thymeleaf-kit" in production)
        assertTrue("TEST :platform:thymeleaf-kit" in tests, run.output)
        assertEquals(TaskOutcome.SUCCESS, run.task(":apps:one:verifySources")?.outcome)
        assertFalse(run.tasks.any { it.path.startsWith(":apps:two:") })
        val ui = runner(":samples:architecture:tasks", "--all").build()
        assertTrue("uiCheck" in ui.output)
    }

    @Test
    fun `the AI library uses the version platform and only reaches opted in servers`() {
        val registration = root.resolve("delivery/apps.json")
        registration.writeText(registration.readText().replace("thymeleaf-kit", "thymeleaf-kit\",\"ai-client"))
        append("platform/ai-client", """dependencies { implementation(platform(project(":platform:server-versions"))) }""")
        addGraphProbe("apps/one")
        addGraphProbe("apps/two")
        addGraphProbe("platform/ai-client")
        val library = runner(":platform:ai-client:inspectGraph").build()
        assertTrue("MAIN :platform:server-versions" in library.output.lines(), library.output)
        val enabled = runner(":apps:one:inspectGraph").build()
        assertTrue("MAIN :platform:ai-client" in enabled.output.lines(), enabled.output)
        val disabled = runner(":apps:two:inspectGraph").build()
        assertFalse("MAIN :platform:ai-client" in disabled.output.lines(), disabled.output)
    }

    @ParameterizedTest
    @CsvSource(
        "platform/ai-client, implementation, apps/one",
        "platform/ai-client, testImplementation, samples/architecture",
        "platform/ai-client, runtimeOnly, apps/one/cli",
        "platform/ai-client, api, platform/admin-login",
        "platform/ai-client, testImplementation, platform/architecture-tests",
        "platform/ai-client, implementation, platform/quality-rules",
        "apps/two, implementation, platform/ai-client",
        "apps/one/cli, implementation, platform/ai-client",
        "apps/one, implementation, apps/two",
        "apps/one, testImplementation, apps/two",
        "apps/one, detektPlugins, apps/two",
        "apps/one, runtimeOnly, platform/architecture-tests",
        "apps/one, implementation, platform/quality-rules",
        "apps/one, implementation, platform/thymeleaf-kit",
        "apps/one, testImplementation, platform/thymeleaf-kit",
        "apps/one/cli, implementation, apps/one",
        "apps/one/cli, implementation, platform/server-versions",
        "apps/one, implementation, apps/one/cli",
        "apps/two, testImplementation, platform/thymeleaf-kit",
        "platform/architecture-tests, implementation, apps/one",
        "apps/one, testImplementation, samples/architecture",
        "samples/architecture, implementation, apps/two",
    )
    fun `reject a forbidden edge even during configuration`(
        from: String,
        scope: String,
        to: String,
    ) {
        append(from, """dependencies { add("$scope", project("${path(to)}")) }""")
        reject("Forbidden project dependency: ${path(from)} [$scope] -> ${path(to)}", "help")
    }

    @Test
    fun `reject a project substituted for an indirect dependency`() {
        publish("bridge", "1", "<dependency><groupId>fixture</groupId><artifactId>indirect</artifactId><version>1</version></dependency>")
        append(
            "apps/one",
            """
            dependencies { implementation("fixture:bridge:1") }
            configurations.compileClasspath {
                resolutionStrategy.dependencySubstitution {
                    substitute(module("fixture:indirect")).using(project(":apps:two"))
                }
            }
        """,
        )
        reject(
            "Forbidden project dependency: :apps:one [compileClasspath] -> :apps:two",
            ":apps:one:dependencies",
            "--configuration",
            "compileClasspath",
        )
    }

    @ParameterizedTest
    @CsvSource(
        "testImplementation, ../two/build/classes/kotlin/main, :apps:two",
        "implementation, ../two/build/libs/application.jar, :apps:two",
        "implementation, libs/renamed.jar, :apps:one",
        "detektPlugins, ../../platform/architecture-tests/build/classes, :platform:architecture-tests",
    )
    fun `local files cannot bypass project edges`(
        scope: String,
        file: String,
        owner: String,
    ) {
        append("apps/one", """dependencies { add("$scope", files("$file")) }""")
        reject("Forbidden file: :apps:one [$scope] -> $owner", "help")
    }

    @ParameterizedTest
    @CsvSource("java, Other.java", "resources, db/migration/V1__foreign.sql", "kotlin, Other.kt")
    fun `reject imported code or resources`(
        kind: String,
        file: String,
    ) {
        write("apps/two/src/main/$kind/$file", "foreign")
        append("apps/one", """sourceSets.main { $kind.srcDir("../two/src/main/$kind") }""")
        reject("Forbidden file: :apps:one [main] -> :apps:two", ":apps:one:verifySources")
    }

    @Test
    fun `every server must apply the Spring convention`() {
        write("apps/two/build.gradle.kts", "plugins { java }")
        reject(":apps:two requires homelab.spring-app", "help")
    }

    @Test
    fun `a server build cannot skip registering its architecture suite`() {
        reject(":apps:two:verifyArchitecture requires a HexagonalArchitectureTest suite", ":apps:two:verifyArchitecture", "-x", "test")
    }

    @Test
    fun `test support and runtime libraries can be enabled separately from delivery`() {
        val settings = root.resolve("settings.gradle")
        settings.writeText(
            settings.readText().replace(
                "sample('architecture', 'thymeleaf-kit')",
                """
            platform('fixture-db', Role.TEST_SUPPORT)
            platform('fixture-login', Role.LIBRARY)
            sample('architecture', 'fixture-db', 'fixture-login')
        """,
            ),
        )
        write("platform/fixture-db/build.gradle.kts", """plugins { id("homelab.test-support") }""")
        write("platform/fixture-login/build.gradle.kts", """plugins { id("homelab.quality") }""")
        addGraphProbe("samples/architecture")
        val selected = runner(":samples:architecture:inspectGraph").build().output.lines()
        assertTrue("MAIN :platform:fixture-login" in selected, selected.toString())
        assertFalse("MAIN :platform:fixture-db" in selected)
        assertTrue("TEST :platform:fixture-db" in selected, selected.toString())
        assertTrue("TEST :platform:architecture-tests" in selected, selected.toString())
    }

    @Test
    fun `a changed package manager or shared linter cannot drift between UIs`() {
        val manifest = root.resolve("delivery/apps.json")
        manifest.writeText(manifest.readText().replace("\"capabilities\":[]", """ "capabilities":["react-vite"] """))
        val toml = root.resolve("gradle/libs.versions.toml").readLines()

        fun version(key: String) = toml.single { it.startsWith("$key = ") }.substringAfter('"').substringBefore('"')
        val pkg = """{"packageManager":"pnpm@${version(
            "pnpm",
        )}","devDependencies":{"@eslint/js":"1.0.0","eslint":"1.0.0","globals":"1.0.0","prettier":"1.0.0"}}"""
        val tools = "platform/thymeleaf-kit/config/ui/tool-versions.properties"
        val react = "apps/two/frontend/package.json"
        write(tools, "node=${version("node")}\npnpm=${version("pnpm")}")
        write("platform/thymeleaf-kit/package.json", pkg)
        write(react, pkg)
        runner("verifyUiTools").build()
        write(react, pkg.replace("pnpm@", "npm@"))
        reject("must declare pnpm@", "verifyUiTools")
        write(react, pkg.replace("1.0.0", "1.0.1"))
        reject("Expected one pinned version of @eslint/js", "verifyUiTools")
        write(tools, "node=0.0.0")
        reject("Exported Node/pnpm versions", "verifyUiTools")
    }

    @Test
    fun `a test contract can be consumed on the test runtime only`() {
        contractFixture()
        append(
            "apps/one",
            """dependencies { testImplementation(project(path = ":platform:admin-login", configuration = "loginTestContracts")) }""",
        )
        val result = runner(":apps:one:verifyTestRuntimeClasspath", "--write-locks").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":apps:one:verifyTestRuntimeClasspath")?.outcome)
    }

    @ParameterizedTest
    @ValueSource(strings = ["implementation", "runtimeOnly", "compileOnly"])
    fun `a test contract is rejected on a direct production edge`(scope: String) {
        contractFixture()
        append("apps/one", """dependencies { $scope(project(path = ":platform:admin-login", configuration = "loginTestContracts")) }""")
        reject("Forbidden test contract: :apps:one [$scope] -> :platform:admin-login [loginTestContracts]", "help")
    }

    @Test
    fun `a test contract cannot be inherited by runtimeClasspath`() {
        contractFixture()
        append(
            "apps/one",
            """
            dependencies { testImplementation(project(path = ":platform:admin-login", configuration = "loginTestContracts")) }
            configurations.runtimeClasspath { extendsFrom(configurations.testImplementation.get()) }
            """,
        )
        reject(
            "Forbidden test contract: :apps:one [runtimeClasspath] -> :platform:admin-login [loginTestContracts]",
            ":apps:one:verifyRuntimeClasspath",
            "--write-locks",
        )
    }

    @Test
    fun `a renamed test contract behind another variant fails the resolved file check`() {
        contractFixture()
        append(
            "apps/one",
            """dependencies { runtimeOnly(project(path = ":platform:admin-login", configuration = "mirror")) }""",
        )
        reject("Test contract artifact in production: :apps:one:verifyRuntimeClasspath", ":apps:one:verifyRuntimeClasspath", "--write-locks")
    }

    @Test
    fun `a test contract fails package verification even if it was in the expected libraries`() {
        val contract = contractFixture()
        val archive = root.resolve("apps/one/application.jar")
        JarOutputStream(archive.outputStream()).use {
            it.putNextEntry(JarEntry("BOOT-INF/lib/${contract.name}"))
            it.write(contract.readBytes())
        }
        append(
            "apps/one",
            """
            tasks.register<homelab.VerifyApplicationJar>("verifyFixtureJar") {
                archive.set(layout.projectDirectory.file("application.jar"))
                bootVersion.set("fixture")
                libraries.from(layout.projectDirectory.file("../../platform/admin-login/renamed.jar"))
            }
            """,
        )
        reject("Test contract artifact in production: :apps:one:verifyFixtureJar", ":apps:one:verifyFixtureJar")
    }

    private fun contractFixture(): File {
        val manifest = root.resolve("delivery/apps.json")
        manifest.writeText(manifest.readText().replace("\"kotlin-cli\"", "\"kotlin-cli\",\"admin-login\""))
        write("gradle.properties", "kotlin.stdlib.default.dependency=false")
        write(
            "platform/admin-login/build.gradle.kts",
            """
            plugins { id("homelab.quality") }
            for (name in listOf("loginTestContracts", "mirror")) {
                configurations.consumable(name)
                artifacts.add(name, file("renamed.jar"))
            }
            """,
        )
        // Keep this offline fixture focused on the selected variant and its real artifact.
        append(
            "apps/one",
            """
            configurations.testImplementation { setExtendsFrom(emptyList()); dependencies.clear() }
            configurations.testRuntimeClasspath { setExtendsFrom(listOf(configurations.testImplementation.get())) }
            configurations.runtimeClasspath { setExtendsFrom(listOf(configurations.runtimeOnly.get())) }
            configurations.runtimeOnly { dependencies.clear() }
            """,
        )
        val file = root.resolve("platform/admin-login/renamed.jar")
        val attributes = Manifest()
        attributes.mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
        attributes.mainAttributes.putValue(TEST_CONTRACT_MARKER, "true")
        JarOutputStream(file.outputStream(), attributes).close()
        return file
    }

    private fun addGraphProbe(module: String) {
        append(
            module,
            """
            tasks.register("inspectGraph") {
                val main = configurations.compileClasspath.get()
                val tests = configurations.testCompileClasspath.get()
                doLast {
                    for ((scope, config) in mapOf("MAIN" to main, "TEST" to tests)) {
                        for (item in config.incoming.resolutionResult.allComponents) {
                            val project = item.id as? org.gradle.api.artifacts.component.ProjectComponentIdentifier
                            println(scope + " " + (project?.projectPath ?: item.id.displayName))
                        }
                    }
                }
            }
        """,
        )
    }

    private fun publish(
        name: String,
        version: String,
        dependency: String = "",
    ) {
        val prefix = "maven/fixture/$name/$version/$name-$version"
        write(
            "$prefix.pom",
            """
            <project><modelVersion>4.0.0</modelVersion>
            <groupId>fixture</groupId><artifactId>$name</artifactId><version>$version</version>
            <dependencies>$dependency</dependencies></project>
        """,
        )
        JarOutputStream(root.resolve("$prefix.jar").outputStream()).close()
    }

    private fun write(
        path: String,
        text: String,
    ) {
        val file = root.resolve(path)
        file.parentFile.mkdirs()
        file.writeText(text.trimIndent() + "\n")
    }

    private fun append(
        module: String,
        script: String,
    ) = root.resolve("$module/build.gradle.kts").appendText(script.trimIndent() + "\n")

    private fun path(module: String) = ":" + module.replace('/', ':')

    private fun reject(
        reason: String,
        vararg tasks: String,
    ) {
        val failure = runner(*tasks).buildAndFail()
        assertTrue(failure.output.contains(reason), failure.output)
    }

    private fun runner(vararg tasks: String) =
        GradleRunner
            .create()
            .withProjectDir(root)
            .withPluginClasspath()
            .withArguments("--offline", "--max-workers=1", *tasks)
}

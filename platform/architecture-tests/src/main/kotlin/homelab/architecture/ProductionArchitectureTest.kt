package homelab.architecture

import com.tngtech.archunit.core.importer.ClassFileImporter
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.nio.file.Path

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class ProductionArchitectureTest(
    private val root: String,
    private val applicationClass: String,
    private val contextAggregates: Map<String, Set<String>>,
    private val additionalProductionTypes: Set<String>,
) {
    private val packages = ArchitecturePackages(root)
    private val dddRules = DddArchitectureRules(root)
    private val contextRules = BoundedContextArchitectureRules(root, contextAggregates.keys)
    private val aggregateRoots = contextAggregates.flatMap { (context, roots) -> roots.map { "$root.$context.domain.$it" } }
    private val productionClasses = ClassFileImporter().importPaths(productionPaths())

    init {
        require(productionClasses.isNotEmpty()) { "No production classes found in architecture.productionClasses for $root." }
    }

    private fun productionPaths(): List<Path> {
        val paths =
            requireNotNull(System.getProperty("architecture.productionClasses")) {
                "Run architecture tests with Gradle so all production output directories are supplied."
            }.split(File.pathSeparator)
        require(paths.none { it.isBlank() }) { "Expected the app's production class directories." }
        return paths.map(Path::of)
    }

    @TestFactory
    fun `production code follows every architecture rule`(): List<DynamicTest> =
        (ArchitectureRules(root, applicationClass, additionalProductionTypes).all() + dddRules.all() + contextRules.all()).map { rule ->
            DynamicTest.dynamicTest(rule.description) { rule.check(productionClasses) }
        }

    @Test
    fun `production class scan is nonempty and excludes test fixtures`() {
        assertThat(productionClasses.map { it.name })
            .contains("$root.$applicationClass")
            .containsAll(aggregateRoots)
            .containsAll(additionalProductionTypes)
            .doesNotContain(
                ArchitectureRules::class.java.name,
                DddArchitectureRules::class.java.name,
                BoundedContextArchitectureRules::class.java.name,
                ProductionArchitectureTest::class.java.name,
                javaClass.name,
            ).noneMatch { it.startsWith("architecturefixtures.") }
    }

    @Test
    fun `every production aggregate matches the declared context inventory`() {
        assertThat(productionClasses.filter(dddRules::isAggregateRoot).map { it.name })
            .containsExactlyInAnyOrderElementsOf(aggregateRoots)
    }

    // Exact feature coverage also catches unregistered contexts and accidental nested feature paths.
    @Test
    fun `every business feature is one declared context`() {
        val features =
            productionClasses
                .mapNotNull { packages.location(it.packageName)?.feature }
                .filter { it.isNotEmpty() }
                .map { it.joinToString(".") }
                .toSet()

        assertThat(contextAggregates.keys).noneMatch { '.' in it }
        assertThat(features).containsExactlyInAnyOrderElementsOf(contextAggregates.keys)
    }

    @Test
    fun `shared domain contains only the technical aggregate marker`() {
        val sharedDomain =
            productionClasses.filter {
                val location = packages.location(it.packageName)
                location?.layer == ArchitectureLayer.DOMAIN && location.feature.isEmpty()
            }

        assertThat(sharedDomain.map { it.name }).containsExactly("$root.domain.AggregateRoot")
    }
}

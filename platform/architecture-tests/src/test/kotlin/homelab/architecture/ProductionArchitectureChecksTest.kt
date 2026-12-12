package homelab.architecture

import architecturefixtures.contexts.bad.ordering.OrderStatus
import architecturefixtures.contexts.good.FixtureApplication
import architecturefixtures.contexts.good.domain.AggregateRoot
import architecturefixtures.contexts.good.inventory.application.model.StockView
import architecturefixtures.contexts.good.inventory.domain.stock.Stock
import architecturefixtures.contexts.good.inventory.returns.application.service.ReturnPolicy
import architecturefixtures.contexts.good.ordering.domain.order.Order
import com.tngtech.archunit.lang.ArchRule
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import java.nio.file.Files
import java.nio.file.Path
import architecturefixtures.contexts.bad.FixtureApplication as BadApplication

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class ProductionArchitectureChecksTest {
    @Test
    fun `JUnit exposes the ArchUnit factory and the four inventory checks alongside Modulith`() {
        val methods = ProductionArchitectureTest::class.java.declaredMethods
        assertThat(methods.filter { it.isAnnotationPresent(TestFactory::class.java) }.map { it.name })
            .containsExactly(ProductionArchitectureTest::`production code follows every architecture rule`.name)
        assertThat(methods.filter { it.isAnnotationPresent(Test::class.java) }.map { it.name })
            .containsExactlyInAnyOrder(
                ProductionArchitectureTest::`production class scan is nonempty and excludes test fixtures`.name,
                ProductionArchitectureTest::`every production aggregate matches the declared context inventory`.name,
                ProductionArchitectureTest::`every business feature is one declared context`.name,
                ProductionArchitectureTest::`shared domain contains only the technical aggregate marker`.name,
                ProductionArchitectureTest::`Spring Modulith verifies all production bounded contexts`.name,
            )
    }

    @Test
    fun `production installs every declared rule exactly once`(
        @TempDir output: Path,
    ) {
        copyClasses(output, FixtureApplication::class.java, AggregateRoot::class.java, Order::class.java, Stock::class.java)
        val expected =
            declaredRules(ArchitectureRules(ROOT, APPLICATION)) +
                declaredRules(DddArchitectureRules(ROOT)) +
                declaredRules(BoundedContextArchitectureRules(ROOT, inventory.keys))

        val checks = scan(output.toString())
        val rules = checks.`production code follows every architecture rule`()
        assertThat(rules.map { it.displayName }).hasSize(35).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(expected)
        rules.forEach { it.executable.execute() }
        checks.`every production aggregate matches the declared context inventory`()
        checks.`every business feature is one declared context`()
        checks.`shared domain contains only the technical aggregate marker`()
        assertThatThrownBy { checks.`production class scan is nonempty and excludes test fixtures`() }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining(ROOT)
    }

    @Test
    fun `missing blank and empty production outputs fail before rules can pass vacuously`(
        @TempDir output: Path,
    ) {
        assertThatThrownBy { scan(null) }.isInstanceOf(IllegalArgumentException::class.java).hasMessageContaining("Gradle")
        assertThatThrownBy { scan("") }.isInstanceOf(IllegalArgumentException::class.java).hasMessageContaining("directories")
        assertThatThrownBy { scan(output.toString()) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("No production classes")
    }

    @Test
    fun `unregistered missing and nested contexts cannot disappear from the scan`(
        @TempDir output: Path,
    ) {
        copyClasses(output, Order::class.java, StockView::class.java)
        val missing = inventory - "inventory"
        val stale = inventory + ("stale" to emptySet<String>())
        assertThatThrownBy { scan(output.toString(), missing).`every business feature is one declared context`() }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("inventory")
        assertThatThrownBy { scan(output.toString(), stale).`every business feature is one declared context`() }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("stale")

        copyClasses(output, ReturnPolicy::class.java)
        assertThatThrownBy { scan(output.toString()).`every business feature is one declared context`() }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("inventory.returns")
        val nested = inventory + ("inventory.returns" to emptySet<String>())
        assertThatThrownBy { scan(output.toString(), nested).`every business feature is one declared context`() }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("inventory.returns")
    }

    @Test
    fun `an empty inventory cannot match a bootstrap class or a rootless context`(
        @TempDir output: Path,
    ) {
        copyClasses(output, FixtureApplication::class.java)
        assertThatThrownBy { scan(output.toString(), emptyMap()).`every business feature is one declared context`() }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("not to be empty")
        copyClasses(output, StockView::class.java)
        val noRoots = mapOf("inventory" to emptySet<String>())
        assertThatThrownBy { scan(output.toString(), noRoots).`every production aggregate matches the declared context inventory`() }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("inventory")
            .hasMessageContaining("not to be empty")
    }

    @Test
    fun `an unexpected top-level package without a layer cannot escape registration`(
        @TempDir output: Path,
    ) {
        copyClasses(output, BadApplication::class.java, OrderStatus::class.java)
        val checks = scan(output.toString(), inventory - "ordering", BadApplication::class.java)
        assertThatThrownBy { checks.`Spring Modulith verifies all production bounded contexts`() }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("ordering")
    }

    @Test
    fun `aggregate inventory rejects both an omitted root and an absent root`(
        @TempDir output: Path,
    ) {
        copyClasses(output, Order::class.java)
        val incorrect = mapOf("ordering" to setOf("other.Absent"))
        assertThatThrownBy { scan(output.toString(), incorrect).`every production aggregate matches the declared context inventory`() }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("order.Order")
            .hasMessageContaining("other.Absent")
    }

    // Enumerate declarations independently of all(), including getters and no-argument rule factories.
    private fun declaredRules(provider: Any): List<String> =
        provider.javaClass.declaredMethods
            .filter { it.parameterCount == 0 && ArchRule::class.java.isAssignableFrom(it.returnType) && !it.isSynthetic }
            .map { (checkNotNull(it.invoke(provider)) as ArchRule).description }

    private fun copyClasses(
        output: Path,
        vararg classes: Class<*>,
    ) {
        classes.forEach { type ->
            val resource = type.name.replace('.', '/') + ".class"
            val file = output.resolve(resource)
            Files.createDirectories(file.parent)
            requireNotNull(type.classLoader.getResourceAsStream(resource)).use { Files.copy(it, file) }
        }
    }

    private fun scan(
        paths: String?,
        contexts: Map<String, Set<String>> = inventory,
        application: Class<*> = FixtureApplication::class.java,
    ): ProductionArchitectureTest {
        val previous = System.getProperty(CLASSES)
        try {
            setClassPath(paths)
            return object : ProductionArchitectureTest(application, contexts, emptySet()) {}
        } finally {
            setClassPath(previous)
        }
    }

    private fun setClassPath(paths: String?) {
        if (paths == null) System.clearProperty(CLASSES) else System.setProperty(CLASSES, paths)
    }

    private companion object {
        const val ROOT = "architecturefixtures.contexts.good"
        const val APPLICATION = "FixtureApplication"
        const val CLASSES = "architecture.productionClasses"
        val inventory = mapOf("ordering" to setOf("order.Order"), "inventory" to setOf("stock.Stock"))
    }
}

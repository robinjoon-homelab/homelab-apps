package homelab.architecture

import architecturefixtures.contexts.bad.inventory.StockQuery
import architecturefixtures.contexts.bad.inventory.adapter.inbound.web.ForeignModelAtInbound
import architecturefixtures.contexts.bad.inventory.adapter.inbound.web.ForeignPublicType
import architecturefixtures.contexts.bad.ordering.OrderQuery
import architecturefixtures.contexts.bad.ordering.OrderStatus
import architecturefixtures.contexts.bad.ordering.application.model.OrderView
import architecturefixtures.contexts.good.FixtureApplication
import com.tngtech.archunit.core.importer.ClassFileImporter
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.springframework.modulith.core.Violations
import architecturefixtures.contexts.bad.FixtureApplication as BadApplication

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class BusinessModulesTest {
    private val contexts = setOf("ordering", "inventory")

    @Test
    fun `shared values and root wiring are allowed and technical packages are not modules`() {
        val application = FixtureApplication::class.java
        val classes = ClassFileImporter().importPackages(application.packageName)
        assertThat(classes.map { it.simpleName }).contains("ModuleConfig", "StockEndpoint", "Quantity", "Order", "Stock")
        BusinessModules.verify(application, contexts, classes)
    }

    @Test
    fun `only selected production files are verified even with violations elsewhere on the same classpath`() {
        // The public type is exposed by Modulith. The stricter ArchUnit rule still rejects this dependency.
        verifySelection(ForeignPublicType::class.java, OrderStatus::class.java)
    }

    @Test
    fun `a non-exposed model breaks module verification`() {
        assertThatThrownBy { verifySelection(ForeignModelAtInbound::class.java, OrderView::class.java) }
            .isInstanceOf(Violations::class.java)
            .hasMessageContaining("non-exposed type")
            .hasMessageContaining(OrderView::class.java.name)
            .hasMessageContaining(ForeignModelAtInbound::class.java.name)
    }

    @Test
    fun `a cycle between public interfaces breaks module verification`() {
        assertThatThrownBy { verifySelection(StockQuery::class.java, OrderQuery::class.java) }
            .isInstanceOf(Violations::class.java)
            .hasMessageContaining("Cycle detected")
            .hasMessageContaining("ordering")
            .hasMessageContaining("inventory")
    }

    private fun verifySelection(vararg types: Class<*>) {
        val application = BadApplication::class.java
        val production = ClassFileImporter().importClasses(application, *types)
        BusinessModules.verify(application, contexts, production)
    }
}

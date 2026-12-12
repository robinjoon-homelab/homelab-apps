package homelab.samples.architecture.architecture

import homelab.architecture.ProductionArchitectureTest
import homelab.samples.architecture.ArchitectureApplication

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        applicationClass = ArchitectureApplication::class.java,
        contextAggregates =
            mapOf(
                "todo" to setOf("todo.Todo"),
                "ordering" to setOf("order.Order", "offer.Offer"),
                "inventory" to setOf("stock.StockItem"),
            ),
        additionalProductionTypes = emptySet(),
    )

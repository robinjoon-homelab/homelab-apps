package homelab.samples.architecture.architecture

import homelab.architecture.ProductionArchitectureTest

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        root = "homelab.samples.architecture",
        applicationClass = "ArchitectureApplication",
        contextAggregates =
            mapOf(
                "todo" to setOf("todo.Todo"),
                "ordering" to setOf("order.Order", "offer.Offer"),
                "inventory" to setOf("stock.StockItem"),
            ),
        additionalProductionTypes = emptySet(),
    )

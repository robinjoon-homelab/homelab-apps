package com.example.template.architecture

import homelab.architecture.ProductionArchitectureTest

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        root = "com.example.template",
        applicationClass = "TemplateApplication",
        contextAggregates =
            mapOf(
                "todo" to setOf("todo.Todo"),
                "ordering" to setOf("order.Order", "offer.Offer"),
                "inventory" to setOf("stock.StockItem"),
                "homelab" to setOf("adapter.HomelabAdapter"),
            ),
        additionalProductionTypes = emptySet(),
    )

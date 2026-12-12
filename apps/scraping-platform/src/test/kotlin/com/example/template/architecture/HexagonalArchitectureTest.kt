package com.example.template.architecture

import homelab.architecture.ProductionArchitectureTest

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        root = "com.example.template",
        applicationClass = "TemplateApplication",
        contextAggregates =
            mapOf(
                "homelab" to setOf("adapter.HomelabAdapter"),
            ),
        additionalProductionTypes = emptySet(),
    )

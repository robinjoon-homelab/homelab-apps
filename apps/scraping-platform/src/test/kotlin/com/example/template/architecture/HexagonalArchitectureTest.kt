package com.example.template.architecture

import com.example.template.TemplateApplication
import homelab.architecture.ProductionArchitectureTest

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        applicationClass = TemplateApplication::class.java,
        contextAggregates =
            mapOf(
                "homelab" to setOf("adapter.HomelabAdapter"),
            ),
        additionalProductionTypes = emptySet(),
    )

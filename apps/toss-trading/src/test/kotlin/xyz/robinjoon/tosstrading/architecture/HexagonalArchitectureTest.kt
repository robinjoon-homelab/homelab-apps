package xyz.robinjoon.tosstrading.architecture

import homelab.architecture.ProductionArchitectureTest
import xyz.robinjoon.tosstrading.TossTradingApplication

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        applicationClass = TossTradingApplication::class.java,
        contextAggregates = mapOf("trading" to setOf("account.PaperAccount")),
        additionalProductionTypes = emptySet(),
    )

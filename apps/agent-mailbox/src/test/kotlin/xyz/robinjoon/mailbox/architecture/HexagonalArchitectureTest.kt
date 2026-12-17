package xyz.robinjoon.mailbox.architecture

import homelab.architecture.ProductionArchitectureTest
import xyz.robinjoon.mailbox.MailboxApplication

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        applicationClass = MailboxApplication::class.java,
        contextAggregates = mapOf("delivery" to setOf("letter.Letter")),
        additionalProductionTypes = emptySet(),
    )

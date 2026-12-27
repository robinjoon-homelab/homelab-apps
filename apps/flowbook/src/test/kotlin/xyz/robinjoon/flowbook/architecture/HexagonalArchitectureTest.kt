package xyz.robinjoon.flowbook.architecture

import homelab.architecture.ProductionArchitectureTest
import xyz.robinjoon.flowbook.Application

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        applicationClass = Application::class.java,
        contextAggregates =
            mapOf(
                "design" to setOf("space.Space", "kit.Kit", "flow.Flow", "thread.Thread"),
                "access" to
                    setOf("client.OAuthClient", "authorization.AuthorizationRequest", "connection.Connection", "session.WebSession"),
            ),
        additionalProductionTypes = emptySet(),
    )

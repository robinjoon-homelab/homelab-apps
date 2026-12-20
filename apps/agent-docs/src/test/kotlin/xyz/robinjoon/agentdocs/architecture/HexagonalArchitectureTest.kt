package xyz.robinjoon.agentdocs.architecture

import homelab.architecture.ProductionArchitectureTest
import xyz.robinjoon.agentdocs.AgentDocsApplication

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        applicationClass = AgentDocsApplication::class.java,
        contextAggregates =
            mapOf(
                "workspace" to
                    setOf(
                        "space.Space",
                        "document.Document",
                        "thread.CommentThread",
                        "inbox.InboxItem",
                        "asset.Asset",
                        "upload.UploadGrant",
                        "editsession.EditSession",
                        "template.DocumentTemplate",
                        "lifecycle.LifecycleDefinition",
                    ),
                "webhook" to setOf("endpoint.WebhookEndpoint", "delivery.WebhookDelivery"),
                "access" to
                    setOf(
                        "user.User",
                        "account.AgentAccount",
                        "connection.Connection",
                        "client.OAuthClient",
                        "authorization.AuthorizationRequest",
                        "session.WebSession",
                        "emergency.EmergencyLoginGrant",
                        "membership.SpaceMembership",
                    ),
            ),
        additionalProductionTypes = emptySet(),
    )

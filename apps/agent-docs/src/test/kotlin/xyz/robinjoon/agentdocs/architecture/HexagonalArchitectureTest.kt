package xyz.robinjoon.agentdocs.architecture

import homelab.architecture.ProductionArchitectureTest

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        root = "xyz.robinjoon.agentdocs",
        applicationClass = "AgentDocsApplication",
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

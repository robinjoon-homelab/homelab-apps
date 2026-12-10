package xyz.robinjoon.notionblog.architecture

import homelab.architecture.ProductionArchitectureTest

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        root = "xyz.robinjoon.notionblog",
        applicationClass = "BlogApplication",
        contextAggregates =
            mapOf(
                "blog" to
                    setOf(
                        "post.Post",
                        "publication.BlogPublication",
                        "site.SiteConfiguration",
                        "presentation.PresentationProfile",
                        "sync.SyncState",
                        "home.HomeConfiguration",
                        "category.Category",
                        "series.Series",
                    ),
            ),
        additionalProductionTypes = emptySet(),
    )

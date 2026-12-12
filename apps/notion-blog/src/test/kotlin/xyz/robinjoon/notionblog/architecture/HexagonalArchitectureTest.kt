package xyz.robinjoon.notionblog.architecture

import homelab.architecture.ProductionArchitectureTest
import xyz.robinjoon.notionblog.BlogApplication

class HexagonalArchitectureTest :
    ProductionArchitectureTest(
        applicationClass = BlogApplication::class.java,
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

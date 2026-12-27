package xyz.robinjoon.flowbook.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import xyz.robinjoon.flowbook.application.port.output.SpaceCatalog
import xyz.robinjoon.flowbook.design.adapter.outbound.look.AllowListLookVerifier
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedAssetStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedBrowseStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedFlowListStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedFlowRepository
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedKitRepository
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedOperationStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedReleaseStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedSpaceCatalog
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedSpaceRepository
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedThreadListStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedThreadRepository
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedUploadGrantStore
import xyz.robinjoon.flowbook.design.application.port.output.AssetStore
import xyz.robinjoon.flowbook.design.application.port.output.BrowseStore
import xyz.robinjoon.flowbook.design.application.port.output.FlowListStore
import xyz.robinjoon.flowbook.design.application.port.output.FlowRepository
import xyz.robinjoon.flowbook.design.application.port.output.KitRepository
import xyz.robinjoon.flowbook.design.application.port.output.LookVerifier
import xyz.robinjoon.flowbook.design.application.port.output.OperationStore
import xyz.robinjoon.flowbook.design.application.port.output.ReleaseStore
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.application.port.output.ThreadListStore
import xyz.robinjoon.flowbook.design.application.port.output.ThreadRepository
import xyz.robinjoon.flowbook.design.application.port.output.UploadGrantStore

/** 디자인 시스템과 흐름의 저장소. */
@Configuration(proxyBeanMethods = false)
class DesignStoreConfig {
    @Bean
    fun spaceRepository(): SpaceRepository = ExposedSpaceRepository()

    @Bean
    fun spaceCatalog(): SpaceCatalog = ExposedSpaceCatalog()

    @Bean
    fun kitRepository(): KitRepository = ExposedKitRepository()

    @Bean
    fun releaseStore(): ReleaseStore = ExposedReleaseStore(CACHED_RELEASES)

    @Bean
    fun flowRepository(releases: ReleaseStore): FlowRepository = ExposedFlowRepository(releases)

    @Bean
    fun flowListStore(): FlowListStore = ExposedFlowListStore()

    @Bean
    fun threadRepository(): ThreadRepository = ExposedThreadRepository()

    @Bean
    fun threadListStore(): ThreadListStore = ExposedThreadListStore()

    @Bean
    fun browseStore(): BrowseStore = ExposedBrowseStore()

    @Bean
    fun lookVerifier(): LookVerifier = AllowListLookVerifier()

    @Bean
    fun assetStore(): AssetStore = ExposedAssetStore()

    @Bean
    fun uploadGrantStore(): UploadGrantStore = ExposedUploadGrantStore()

    @Bean
    fun operationStore(): OperationStore = ExposedOperationStore()

    private companion object {
        const val CACHED_RELEASES = 32
    }
}

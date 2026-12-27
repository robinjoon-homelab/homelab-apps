package xyz.robinjoon.flowbook.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import xyz.robinjoon.flowbook.application.port.output.LiveConnections
import xyz.robinjoon.flowbook.design.adapter.outbound.image.DecodingImageInspector
import xyz.robinjoon.flowbook.design.application.port.input.AssetUseCase
import xyz.robinjoon.flowbook.design.application.port.input.BrowseUseCase
import xyz.robinjoon.flowbook.design.application.port.input.DiscussUseCase
import xyz.robinjoon.flowbook.design.application.port.input.FindUseCase
import xyz.robinjoon.flowbook.design.application.port.input.ManageUseCase
import xyz.robinjoon.flowbook.design.application.port.input.ReadUseCase
import xyz.robinjoon.flowbook.design.application.port.input.WriteFlowUseCase
import xyz.robinjoon.flowbook.design.application.port.input.WriteKitUseCase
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
import xyz.robinjoon.flowbook.design.application.service.AssetService
import xyz.robinjoon.flowbook.design.application.service.BrowseService
import xyz.robinjoon.flowbook.design.application.service.DiscussService
import xyz.robinjoon.flowbook.design.application.service.FindService
import xyz.robinjoon.flowbook.design.application.service.FlowWriteService
import xyz.robinjoon.flowbook.design.application.service.ImageCheck
import xyz.robinjoon.flowbook.design.application.service.KitVersions
import xyz.robinjoon.flowbook.design.application.service.KitWriteService
import xyz.robinjoon.flowbook.design.application.service.ManageService
import xyz.robinjoon.flowbook.design.application.service.ReadService
import xyz.robinjoon.flowbook.design.application.service.WriteJournal
import java.time.Clock

/** 디자인 시스템과 흐름의 유스케이스. */
@Configuration(proxyBeanMethods = false)
class DesignConfig(
    private val flows: FlowRepository,
    private val spaces: SpaceRepository,
    private val kits: KitRepository,
    private val releases: ReleaseStore,
) {
    @Bean
    fun writeJournal(
        operations: OperationStore,
        clock: Clock,
    ) = WriteJournal(operations, clock)

    @Bean
    fun imageCheck(assets: AssetStore) = ImageCheck(assets)

    @Bean
    fun assets(
        assets: AssetStore,
        grants: UploadGrantStore,
        connections: LiveConnections,
        clock: Clock,
    ): AssetUseCase = AssetService(assets, grants, spaces, DecodingImageInspector(), connections, clock)

    @Bean
    fun kitVersions() = KitVersions(kits, releases)

    @Bean
    fun find(list: FlowListStore): FindUseCase = FindService(spaces, list)

    @Bean
    fun browse(
        pages: BrowseStore,
        versions: KitVersions,
    ): BrowseUseCase = BrowseService(pages, flows, spaces, versions)

    @Bean
    fun read(
        versions: KitVersions,
        threads: ThreadListStore,
        looks: LookVerifier,
    ): ReadUseCase = ReadService(flows, spaces, versions, threads, looks)

    @Bean
    fun writeFlow(
        threads: ThreadRepository,
        versions: KitVersions,
        images: ImageCheck,
        journal: WriteJournal,
    ): WriteFlowUseCase = FlowWriteService(flows, spaces, threads, versions, images, journal)

    @Bean
    fun writeKit(
        looks: LookVerifier,
        images: ImageCheck,
        journal: WriteJournal,
    ): WriteKitUseCase = KitWriteService(kits, releases, spaces, looks, images, journal)

    @Bean
    fun manage(journal: WriteJournal): ManageUseCase = ManageService(spaces, kits, flows, journal)

    @Bean
    fun discuss(
        threads: ThreadRepository,
        summaries: ThreadListStore,
        journal: WriteJournal,
    ): DiscussUseCase = DiscussService(threads, summaries, flows, journal)
}

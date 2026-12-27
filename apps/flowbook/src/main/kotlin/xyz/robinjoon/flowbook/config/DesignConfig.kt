package xyz.robinjoon.flowbook.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import xyz.robinjoon.flowbook.application.port.output.SpaceCatalog
import xyz.robinjoon.flowbook.design.adapter.outbound.look.AllowListLookVerifier
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedFlowListStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedFlowRepository
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedKitRepository
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedOperationStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedReleaseStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedSpaceCatalog
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedSpaceRepository
import xyz.robinjoon.flowbook.design.application.port.input.FindUseCase
import xyz.robinjoon.flowbook.design.application.port.input.ManageUseCase
import xyz.robinjoon.flowbook.design.application.port.input.ReadUseCase
import xyz.robinjoon.flowbook.design.application.port.input.WriteFlowUseCase
import xyz.robinjoon.flowbook.design.application.port.input.WriteKitUseCase
import xyz.robinjoon.flowbook.design.application.port.output.FlowListStore
import xyz.robinjoon.flowbook.design.application.port.output.FlowRepository
import xyz.robinjoon.flowbook.design.application.port.output.KitRepository
import xyz.robinjoon.flowbook.design.application.port.output.OperationStore
import xyz.robinjoon.flowbook.design.application.port.output.ReleaseStore
import xyz.robinjoon.flowbook.design.application.port.output.SpaceRepository
import xyz.robinjoon.flowbook.design.application.service.FindService
import xyz.robinjoon.flowbook.design.application.service.FlowWriteService
import xyz.robinjoon.flowbook.design.application.service.KitVersions
import xyz.robinjoon.flowbook.design.application.service.KitWriteService
import xyz.robinjoon.flowbook.design.application.service.ManageService
import xyz.robinjoon.flowbook.design.application.service.ReadService
import xyz.robinjoon.flowbook.design.application.service.WriteJournal
import java.time.Clock

@Configuration(proxyBeanMethods = false)
class DesignConfig {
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
    fun operationStore(): OperationStore = ExposedOperationStore()

    @Bean
    fun writeJournal(
        operations: OperationStore,
        clock: Clock,
    ) = WriteJournal(operations, clock)

    @Bean
    fun kitVersions(
        kits: KitRepository,
        releases: ReleaseStore,
    ) = KitVersions(kits, releases)

    @Bean
    fun find(
        spaces: SpaceRepository,
        flows: FlowListStore,
    ): FindUseCase = FindService(spaces, flows)

    @Bean
    fun read(
        flows: FlowRepository,
        spaces: SpaceRepository,
        kits: KitRepository,
        releases: ReleaseStore,
    ): ReadUseCase = ReadService(flows, spaces, kits, releases)

    @Bean
    fun writeFlow(
        flows: FlowRepository,
        spaces: SpaceRepository,
        versions: KitVersions,
        journal: WriteJournal,
    ): WriteFlowUseCase = FlowWriteService(flows, spaces, versions, journal)

    @Bean
    fun writeKit(
        kits: KitRepository,
        releases: ReleaseStore,
        spaces: SpaceRepository,
        journal: WriteJournal,
    ): WriteKitUseCase = KitWriteService(kits, releases, spaces, AllowListLookVerifier(), journal)

    @Bean
    fun manage(
        spaces: SpaceRepository,
        kits: KitRepository,
        flows: FlowRepository,
        journal: WriteJournal,
    ): ManageUseCase = ManageService(spaces, kits, flows, journal)

    private companion object {
        const val CACHED_RELEASES = 32
    }
}

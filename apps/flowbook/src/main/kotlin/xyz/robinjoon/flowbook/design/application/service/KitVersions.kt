package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.FlowOp
import xyz.robinjoon.flowbook.design.application.model.KitChoice
import xyz.robinjoon.flowbook.design.application.port.output.KitRepository
import xyz.robinjoon.flowbook.design.application.port.output.ReleaseStore
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.kit.Kit
import xyz.robinjoon.flowbook.design.domain.kit.KitDesign

/** 디자인 시스템은 버전 번호만 받고, 실제로 발행된 버전에서만 부품 목록을 만든다. */
class KitVersions(
    private val kits: KitRepository,
    private val releases: ReleaseStore,
) {
    /** 이번 연산이 끝났을 때 흐름이 쓰게 될 부품 목록. 발행되지 않은 버전이면 null이다. */
    fun after(
        ops: List<FlowOp>,
        flow: Flow,
    ): PartCatalog? {
        val chosen = ops.filterIsInstance<FlowOp.UseKit>().lastOrNull() ?: return flow.content.kit
        val version = chosen.version ?: kits.find(flow.space)?.released ?: return null
        return releases.find(flow.space, version)?.catalog(flow.space)
    }

    fun kit(space: SpaceId): Kit? = kits.find(space)

    /** 고른 버전의 번호와 내용. 초안이면 번호가 null이다. [usual]은 따로 고르지 않았을 때 쓸 버전이다. */
    fun chosen(
        space: SpaceId,
        choice: KitChoice,
        usual: Int?,
    ): Pair<Int?, KitDesign>? {
        val version =
            when (choice) {
                KitChoice.Usual -> usual ?: kits.find(space)?.released?.takeIf { it > 0 }
                KitChoice.Draft -> null
                is KitChoice.Released -> choice.version
            }
        val design = if (version == null) kits.find(space)?.draft else releases.find(space, version)?.design
        return design?.let { version to it }
    }
}

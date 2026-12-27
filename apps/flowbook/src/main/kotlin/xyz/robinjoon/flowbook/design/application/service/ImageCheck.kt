package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.port.output.AssetStore
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.MAX_NAME
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.asset.AssetRule
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.screen.ImageUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.images
import xyz.robinjoon.flowbook.design.domain.kit.Kit
import java.util.UUID

/** 새로 적은 이미지가 그 스페이스에 올린 것인지 본다. 올린 이미지는 지우지 않으므로 전에 저장한 것은 다시 보지 않는다. */
class ImageCheck(
    private val assets: AssetStore,
) {
    fun missing(
        next: Flow,
        before: Flow,
    ): List<Finding> {
        val known = uses(before).map { it.asset }.toSet()
        return missing(next.space, uses(next).filter { it.asset !in known })
    }

    fun missing(
        next: Kit,
        before: Kit,
    ): List<Finding> {
        val known = uses(before).map { it.asset }.toSet()
        return missing(next.space, uses(next).filter { it.asset !in known })
    }

    private fun uses(flow: Flow): List<ImageUse> =
        flow.content.bodies.flatMap { (node, body) -> body.images().map { it.copy(target = listOf(node.value) + it.target) } }

    private fun uses(kit: Kit): List<ImageUse> =
        kit.draft.parts.flatMap { part ->
            part.spec.inputs.mapNotNull { input ->
                (input.default as? InputValue.Image)?.let { ImageUse(listOf(part.id.value, input.name), it.asset) }
            }
        }

    private fun missing(
        space: SpaceId,
        uses: List<ImageUse>,
    ): List<Finding> {
        val ids = uses.associateWith { use -> runCatching { UUID.fromString(use.asset) }.getOrNull() }
        val wanted = ids.values.filterNotNull().toSet()
        val existing = if (wanted.isEmpty()) emptySet() else assets.existing(space, wanted)
        return uses.filter { ids[it] !in existing }.map { Finding(AssetRule.ASSET_MISSING, it.target, listOf(it.asset.take(MAX_NAME))) }
    }
}

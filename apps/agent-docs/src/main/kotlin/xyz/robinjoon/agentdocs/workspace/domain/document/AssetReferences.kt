package xyz.robinjoon.agentdocs.workspace.domain.document

import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetId
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetMediaType

// Current and historical callers supply their own blocks; this function never loads or changes assets.
object AssetReferences {
    fun of(blocks: List<Block>): Set<AssetId> = of(blocks, designTypes(blocks).keys)

    fun of(
        blocks: List<Block>,
        designAssets: Set<AssetId>,
    ): Set<AssetId> = blocks.filterIsInstance<FlowElement>().mapNotNull(FlowAppearance::imageAsset).toSet() + designAssets

    fun designTypes(blocks: List<Block>): Map<AssetId, Set<AssetMediaType>> =
        FlowDesignAssets(blocks.filterIsInstance<FlowDesignBlock>()).requirements()
}

package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.snapshot

/** 발행한 버전. 바뀌지 않으므로 [Kit]에 두지 않고 따로 저장해 필요한 버전 하나만 읽는다. */
data class Release(
    val version: Int,
    val design: KitDesign,
) {
    /** 흐름이 [Kit]을 참조하지 않고 화면을 검사할 수 있게 옮긴다. */
    fun catalog(space: SpaceId): PartCatalog = PartCatalog(space, version, design.parts.map(Part::spec).snapshot())
}

/** 발행하면 [kit]과 [release]를 함께 저장해야 한다. 바뀐 것이 없으면 둘 다 이미 저장한 값이다. */
data class Publication(
    val kit: Kit,
    val release: Release,
)

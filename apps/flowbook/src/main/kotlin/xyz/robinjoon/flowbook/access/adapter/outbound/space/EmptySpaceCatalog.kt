package xyz.robinjoon.flowbook.access.adapter.outbound.space

import xyz.robinjoon.flowbook.application.model.SpaceSummary
import xyz.robinjoon.flowbook.application.port.output.SpaceCatalog

/** 스페이스를 저장하는 기능이 합쳐질 때까지만 쓰는 임시 구현이다. 그때 이 클래스를 지우고 저장소 구현을 조립한다. */
class EmptySpaceCatalog : SpaceCatalog {
    override fun list(): List<SpaceSummary> = emptyList()
}

package xyz.robinjoon.flowbook.application.port.output

import xyz.robinjoon.flowbook.application.model.SpaceSummary

/** 스페이스를 가진 쪽이 구현한다. 연결을 승인할 때 고를 수 있는 스페이스를 알려 준다. */
interface SpaceCatalog {
    fun list(): List<SpaceSummary>
}

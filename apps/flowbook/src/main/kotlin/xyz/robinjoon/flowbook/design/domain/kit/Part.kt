package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec

data class Usage(
    val whenToUse: String,
    val whenNotToUse: String,
)

/** 부품을 그리는 HTML과 CSS. 에이전트가 쓴 글이므로 허용 목록으로 검사한 뒤에만 저장한다. */
data class PartLook(
    val html: String,
    val css: String,
)

/** [look]은 초안에서만 비울 수 있다. */
data class Part(
    val spec: PartSpec,
    val name: String,
    val usage: Usage,
    val look: PartLook? = null,
) {
    val id: PartId get() = spec.id

    fun detached(): Part = copy(spec = spec.detached())
}

package xyz.robinjoon.flowbook.design.adapter.outbound.look

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.kit.LookRule

/** 모양의 틀린 곳. 줄과 칸은 1부터 센다. */
internal data class LookProblem(
    val rule: LookRule,
    val line: Int,
    val column: Int,
    val value: String,
) {
    /** [source]는 `html`이나 `css`다. */
    fun of(
        part: PartId,
        source: String,
    ) = Finding(
        rule,
        listOf(part.value, source),
        listOf("$line", "$column", value.replace(blanks, " ").trim().take(MAX_VALUE)).filter {
            it.isNotEmpty()
        },
    )

    private companion object {
        const val MAX_VALUE = 60
        val blanks = Regex("\\s+")
    }
}

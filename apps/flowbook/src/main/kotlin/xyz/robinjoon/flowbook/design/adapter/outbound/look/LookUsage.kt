package xyz.robinjoon.flowbook.design.adapter.outbound.look

import com.helger.css.decl.CSSSelectorAttribute
import com.helger.css.decl.CSSSelectorMemberHost
import com.helger.css.decl.ECSSAttributeOperator
import com.helger.css.reader.CSSReader
import org.jsoup.parser.Parser
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.kit.PartLook

/**
 * 모양이 실제로 쓰는 입력값과 상태.
 *
 * 에이전트는 그린 결과를 볼 수 없다. 모양에 나오지 않는 값만 바꾼 상태는 화면과 똑같이 그려지는데도 다른 상태로 세어진다.
 */
internal class LookUsage(
    look: PartLook,
) {
    private val elements =
        Parser
            .htmlParser()
            .parseInput(look.html, "")
            .body()
            .allElements
    private val inHtml =
        elements
            .flatMap { element ->
                val texts = element.textNodes().map { it.wholeText } + element.attributes().map { it.value }
                texts.flatMap { text -> placeholder.findAll(text).map { it.groupValues[1] } } +
                    listOf(element.attr("data-when").substringBefore('='))
            }.toSet()

    // 선언이 없는 규칙은 아무것도 그리지 않는다.
    private val onHost =
        CSSReader
            .readFromString(look.css)
            ?.allStyleRules
            .orEmpty()
            .filter { it.hasDeclarations() }
            .flatMap { it.allSelectors }
            .flatMap { it.allMembers }
            .filterIsInstance<CSSSelectorMemberHost>()
            .flatMap { it.selector.allMembers }
            .filterIsInstance<CSSSelectorAttribute>()

    /** 글자와 이미지는 호스트 속성으로 붙지 않으므로 HTML에 나와야 한다. */
    fun shows(input: Input): Boolean =
        input.name in inHtml || (input.type !in setOf(InputType.Text, InputType.Image) && onHost.any { it.attrName == input.name })

    fun draws(state: String): Boolean =
        onHost.any { it.attrName == STATE && it.operator == ECSSAttributeOperator.EQUALS && it.attrValue?.trim('"', '\'') == state }

    private companion object {
        const val STATE = "state"
        val placeholder = Regex("\\{\\{([a-z0-9-]+)}}")
    }
}

package xyz.robinjoon.flowbook.design.adapter.outbound.look

import org.jsoup.nodes.Attribute
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.Range
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.kit.LookRule
import xyz.robinjoon.flowbook.design.domain.kit.TokenKind

/** 부품의 HTML을 jsoup으로 해석해 태그, 속성, 입력값과 자리의 이름을 견준다. */
internal class LookHtmlCheck(
    private val allowed: AllowedLook,
    private val values: CssValueCheck,
    private val spec: PartSpec,
) {
    fun problems(html: String): List<LookProblem> {
        // 조각만 해석하면 jsoup이 멀쩡한 글에도 끝에서 오류를 낸다. 정해진 문서 안에 넣어 읽는다.
        val parser = Parser.htmlParser().setTrackErrors(1).setTrackPosition(true)
        val nodes = parser.parseInput("$OPENING$html$CLOSING", "").body().childNodes()
        parser.errors.firstOrNull()?.let {
            return listOf(problemAt(html, (it.position - OPENING.length).coerceIn(0, html.length), LookRule.LOOK_BROKEN, ""))
        }
        val visible = nodes.filterNot { it is TextNode && it.isBlank }
        val root = visible.singleOrNull() as? Element ?: return listOf(LookProblem(LookRule.ROOT_NOT_SINGLE, 1, 1, "${visible.size}"))
        val elements = root.allElements
        return elements.flatMap(::element).sortedWith(compareBy(LookProblem::line, LookProblem::column)) + missingSlots(elements)
    }

    private fun element(element: Element): List<LookProblem> {
        val svg = isSvg(element)
        val tags = if (svg) allowed.svgTags else allowed.htmlTags
        if (element.normalName() !in tags) return listOf(at(element, LookRule.TAG_NOT_ALLOWED, element.tagName()))
        return element.childNodes().mapNotNull(::content) +
            element.attributes().mapNotNull { attribute(element, it, svg) } +
            listOfNotNull(at(element, LookRule.LOOK_SLOT_UNKNOWN, "").takeIf { element.normalName() == SLOT && !element.hasAttr(NAME) })
    }

    private fun content(node: Node): LookProblem? =
        when (node) {
            is Element -> null
            is TextNode -> template(node.wholeText)?.let { (rule, value) -> at(node, rule, value) }
            else -> at(node, LookRule.TAG_NOT_ALLOWED, node.nodeName())
        }

    private fun attribute(
        element: Element,
        attribute: Attribute,
        svg: Boolean,
    ): LookProblem? {
        val name = attribute.key.lowercase()
        val where = element.attributes().sourceRange(attribute.key).nameRange()
        if (!allowed.allowsAttribute(element.normalName(), svg, name)) return at(where, LookRule.ATTRIBUTE_NOT_ALLOWED, name)
        return problem(element, name, attribute.value, svg)?.let { (rule, value) -> at(where, rule, value) }
    }

    private fun problem(
        element: Element,
        name: String,
        value: String,
        svg: Boolean,
    ): Pair<LookRule, String>? =
        when {
            name == "data-when" -> condition(value)
            name == "src" -> source(value)
            name == NAME && element.normalName() == SLOT -> unknownSlot(value)
            name == "type" -> (LookRule.VALUE_NOT_ALLOWED to value).takeIf { value !in allowed.typeValues }
            svg && name in allowed.svgColorAttributes -> svgColor(value)
            svg && !isCommon(name) -> (LookRule.VALUE_NOT_ALLOWED to value).takeIf { !svgValue.matches(value) }
            else -> template(value)
        }

    private fun isCommon(name: String) = name == "class" || name == "role" || name.startsWith("aria-")

    private fun svgColor(value: String): Pair<LookRule, String>? {
        val unknown = values.unknownToken(value)
        val misplaced = values.misplacedToken(value, setOf(TokenKind.COLOR))
        return when {
            unknown != null -> LookRule.LOOK_TOKEN_UNKNOWN to unknown
            misplaced != null -> LookRule.LOOK_TOKEN_KIND to misplaced
            else -> (LookRule.VALUE_NOT_ALLOWED to value).takeIf { !values.isSvgColor(value) }
        }
    }

    private fun unknownSlot(name: String) = (LookRule.LOOK_SLOT_UNKNOWN to name).takeIf { spec.slot(name) == null }

    // `이름`은 값이 있을 때, `이름=값`은 값이 같을 때만 남긴다. `이름=false`는 꺼졌거나 값이 없을 때라 어느 입력값에나 쓴다.
    // 고를 수 없는 값을 적으면 영영 보이지 않는다.
    private fun condition(value: String): Pair<LookRule, String>? {
        val name = value.substringBefore('=')
        val input = spec.input(name) ?: return LookRule.LOOK_INPUT_UNKNOWN to name
        val expected = value.substringAfter('=', "").takeIf { '=' in value } ?: return null
        return (LookRule.VALUE_NOT_ALLOWED to value).takeIf { !input.canBe(expected) }
    }

    private fun Input.canBe(value: String): Boolean =
        when (val type = type) {
            is InputType.Choice -> value == ABSENT || value in type.options
            InputType.Flag -> value == ABSENT || value == "true"
            InputType.Text -> true
            InputType.Image -> value == ABSENT
        }

    private fun source(value: String): Pair<LookRule, String>? {
        val name = placeholder.matchEntire(value)?.groupValues?.get(1) ?: return LookRule.VALUE_NOT_ALLOWED to value
        val input = spec.input(name) ?: return LookRule.LOOK_INPUT_UNKNOWN to name
        return (LookRule.VALUE_NOT_ALLOWED to value).takeIf { input.type != InputType.Image }
    }

    // 이미지 입력값은 첨부 ID라서 글자로 보일 것이 없다. img의 src에만 쓴다.
    private fun template(text: String): Pair<LookRule, String>? {
        for (found in placeholder.findAll(text)) {
            val input = spec.input(found.groupValues[1]) ?: return LookRule.LOOK_INPUT_UNKNOWN to found.groupValues[1]
            if (input.type == InputType.Image) return LookRule.VALUE_NOT_ALLOWED to found.value
        }
        return (LookRule.VALUE_NOT_ALLOWED to text).takeIf { braces.containsMatchIn(placeholder.replace(text, "")) }
    }

    private fun missingSlots(elements: List<Element>): List<LookProblem> {
        val shown = elements.filter { it.normalName() == SLOT }.map { it.attr(NAME) }.toSet()
        return spec.slots.filter { it.name !in shown }.map { LookProblem(LookRule.LOOK_SLOT_MISSING, 1, 1, it.name) }
    }

    private fun isSvg(element: Element) = element.tag().namespace() == Parser.NamespaceSvg

    private fun at(
        node: Node,
        rule: LookRule,
        value: String,
    ) = at(node.sourceRange(), rule, value)

    private fun at(
        range: Range,
        rule: LookRule,
        value: String,
    ) = LookProblem(rule, (range.start().lineNumber() - 1).coerceAtLeast(1), range.start().columnNumber().coerceAtLeast(1), value)

    private companion object {
        // 줄 번호를 셀 때 한 줄만 빼면 되도록 틀은 첫 줄에 모두 적는다.
        const val OPENING = "<!DOCTYPE html><html><head><title></title></head><body>\n"
        const val CLOSING = "</body></html>"
        const val SLOT = "slot"
        const val NAME = "name"
        const val ABSENT = "false"
        val placeholder = Regex("\\{\\{([a-z0-9-]+)}}")
        val braces = Regex("\\{\\{|}}")
        val svgValue = Regex("[\\w\\s.,()+%-]*")
    }
}

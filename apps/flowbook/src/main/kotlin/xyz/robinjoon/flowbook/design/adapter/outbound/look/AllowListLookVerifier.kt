package xyz.robinjoon.flowbook.design.adapter.outbound.look

import xyz.robinjoon.flowbook.design.application.port.output.LookVerifier
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.kit.KitDesign
import xyz.robinjoon.flowbook.design.domain.kit.KitRule
import xyz.robinjoon.flowbook.design.domain.kit.LookRule
import xyz.robinjoon.flowbook.design.domain.kit.Part
import xyz.robinjoon.flowbook.design.domain.kit.PartLook

/** 웹과 함께 쓰는 허용 목록으로 모양과 토큰 값을 검사한다. 웹도 그릴 때 같은 목록으로 다시 거른다. */
class AllowListLookVerifier : LookVerifier {
    private val allowed = AllowedLook.load()
    private val tokenValues = TokenValueCheck(allowed)

    override fun verify(design: KitDesign): List<Finding> {
        val tokens = design.tokens.associate { it.name to it.kind }
        val css = LookCssCheck(allowed, tokens)
        val values = CssValueCheck(allowed, tokens)
        return design.tokens
            .filterNot(tokenValues::accepts)
            .map { Finding(LookRule.TOKEN_VALUE_INVALID, listOf(it.name), listOf(it.kind.name)) } +
            design.parts.flatMap { part ->
                hostNames(part) + part.look?.let { look(part, it, css, LookHtmlCheck(allowed, values, part.spec)) }.orEmpty()
            }
    }

    override fun unseen(design: KitDesign): List<Finding> =
        design.parts.flatMap { part -> part.look?.let { unseen(part, LookUsage(it)) }.orEmpty() }

    private fun unseen(
        part: Part,
        usage: LookUsage,
    ): List<Finding> {
        val states = (part.spec.states - PartState.DEFAULT).map { it.name }.filterNot { usage.draws(it.lowercase()) }
        return part.spec.inputs
            .filterNot(usage::shows)
            .map { Finding(LookRule.LOOK_INPUT_UNSEEN, listOf(part.id.value, it.name)) } +
            listOfNotNull(Finding(LookRule.LOOK_STATE_UNSEEN, listOf(part.id.value), states).takeIf { states.isNotEmpty() })
    }

    private fun hostNames(part: Part): List<Finding> =
        part.spec.inputs
            .filter { (it.type is InputType.Choice || it.type == InputType.Flag) && !allowed.allowsOnHost(it.name) }
            .map { Finding(KitRule.RESERVED_NAME, listOf(part.id.value, it.name)) }

    private fun look(
        part: Part,
        look: PartLook,
        css: LookCssCheck,
        html: LookHtmlCheck,
    ): List<Finding> =
        tooLong(part.id, HTML, look.html, allowed.maxHtmlBytes)
            .ifEmpty { html.problems(look.html).map { it.of(part.id, HTML) } } +
            tooLong(part.id, CSS, look.css, allowed.maxCssBytes)
                .ifEmpty { css.problems(look.css).map { it.of(part.id, CSS) } }

    private fun tooLong(
        part: PartId,
        source: String,
        text: String,
        limit: Int,
    ): List<Finding> =
        if (text.toByteArray().size <=
            limit
        ) {
            emptyList()
        } else {
            listOf(Finding(LookRule.LOOK_TOO_LONG, listOf(part.value, source), listOf("$limit")))
        }

    private companion object {
        const val HTML = "html"
        const val CSS = "css"
    }
}

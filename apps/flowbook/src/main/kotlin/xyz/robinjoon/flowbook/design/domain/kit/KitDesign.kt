package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.MAX_NAME
import xyz.robinjoon.flowbook.design.domain.MAX_NOTE
import xyz.robinjoon.flowbook.design.domain.MAX_TEXT
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.duplicateIds
import xyz.robinjoon.flowbook.design.domain.hasVisibleText
import xyz.robinjoon.flowbook.design.domain.invalidIds
import xyz.robinjoon.flowbook.design.domain.snapshot
import xyz.robinjoon.flowbook.design.domain.tooLong

/** 초안과 발행한 버전이 함께 쓰는 토큰과 부품 묶음. */
data class KitDesign(
    val tokens: List<Token> = emptyList(),
    val parts: List<Part> = emptyList(),
) {
    fun detached(): KitDesign = copy(tokens = tokens.snapshot(), parts = parts.map(Part::detached).snapshot())

    /** 초안에도 저장하지 않는 오류. */
    internal fun errors(): List<Finding> =
        invalidIds(tokens.map { listOf(it.name) }) +
            duplicateIds(tokens.map { listOf(it.name) }) +
            invalidIds(parts.map { listOf(it.id.value) }) +
            duplicateIds(parts.map { listOf(it.id.value) }) +
            parts.flatMap(::errors) +
            tokens.flatMap {
                listOfNotNull(
                    tooLong(listOf(it.name), it.value, MAX_NOTE),
                    tooLong(listOf(it.name, "usage"), it.usage, MAX_NOTE),
                )
            } +
            parts.flatMap(::tooLong)

    // 부품 ID와 입력값 이름은 화면을 적는 문법에서 태그와 속성 이름이 되고, 토큰 이름은 CSS 변수 이름이 된다.
    private fun errors(part: Part): List<Finding> {
        val id = part.id.value
        val inputs = part.spec.inputs.map { listOf(id, it.name) }
        val slots = part.spec.slots.map { listOf(id, it.name) }
        return invalidIds(inputs + slots) + duplicateIds(inputs) + duplicateIds(slots) +
            (listOf(listOf(id)).filter { id in reservedParts } + inputs.filter { it.last() in reservedInputs })
                .map { Finding(KitRule.RESERVED_NAME, it) } +
            part.spec.inputs
                .filter { input -> input.default?.let(input.type::accepts) == false }
                .map { Finding(KitRule.DEFAULT_MISMATCH, listOf(id, it.name), it.type.expected()) }
    }

    private fun tooLong(part: Part): List<Finding> {
        val id = part.id.value
        return listOfNotNull(
            tooLong(listOf(id, "name"), part.name, MAX_NAME),
            tooLong(listOf(id, "use"), part.usage.whenToUse, MAX_NOTE),
            tooLong(listOf(id, "avoid"), part.usage.whenNotToUse, MAX_NOTE),
        ) + part.spec.inputs.mapNotNull { tooLong(listOf(id, it.name), (it.default as? InputValue.Text)?.value, MAX_TEXT) }
    }

    /** 발행하려면 채워야 하는 조건 가운데 빠진 것. */
    internal fun unpublishable(): List<Finding> =
        (requiredTokens - tokens.map { it.kind }.toSet()).map { Finding(KitRule.TOKEN_MISSING, values = listOf(it.name)) } +
            listOfNotNull(
                Finding(KitRule.PART_MISSING).takeIf { parts.isEmpty() },
                Finding(KitRule.LAYOUT_PART_MISSING).takeIf { parts.none { it.spec.role == Role.LAYOUT } },
            ) +
            tokens.flatMap(::blanks) +
            parts.flatMap { blanks(it) + states(it) }

    private fun blanks(token: Token): List<Finding> =
        listOfNotNull(
            KitRule.TOKEN_VALUE_MISSING.takeUnless { token.value.hasVisibleText() },
            KitRule.TOKEN_USAGE_MISSING.takeUnless { token.usage.hasVisibleText() },
        ).map { Finding(it, listOf(token.name)) }

    private fun blanks(part: Part): List<Finding> =
        listOfNotNull(
            LookRule.LOOK_MISSING.takeIf { part.look == null },
            KitRule.PART_NAME_MISSING.takeUnless { part.name.hasVisibleText() },
            KitRule.WHEN_TO_USE_MISSING.takeUnless { part.usage.whenToUse.hasVisibleText() },
            KitRule.WHEN_NOT_TO_USE_MISSING.takeUnless { part.usage.whenNotToUse.hasVisibleText() },
        ).map { Finding(it, listOf(part.id.value)) } +
            part.spec.inputs
                .filter { it.type is InputType.Choice && it.type.options.isEmpty() }
                .map { Finding(KitRule.OPTIONS_MISSING, listOf(part.id.value, it.name)) }

    private fun states(part: Part): List<Finding> {
        val missing = requiredStates[part.spec.role].orEmpty() - part.spec.states
        return if (missing.isEmpty()) {
            emptyList()
        } else {
            listOf(
                Finding(KitRule.PART_STATE_MISSING, listOf(part.id.value), missing.map { it.name }),
            )
        }
    }

    private companion object {
        val reservedParts = setOf("exception", "slot")
        val reservedInputs = setOf("el", "go", "stay", "state", "repeat", "hidden")
        val requiredTokens = listOf(TokenKind.COLOR, TokenKind.TEXT, TokenKind.SPACE, TokenKind.RADIUS)
        val requiredStates =
            mapOf(
                Role.ACTION to listOf(PartState.DISABLED, PartState.BUSY),
                Role.INPUT to listOf(PartState.DISABLED, PartState.ERROR),
                Role.CHOICE to listOf(PartState.DISABLED),
            )
    }
}

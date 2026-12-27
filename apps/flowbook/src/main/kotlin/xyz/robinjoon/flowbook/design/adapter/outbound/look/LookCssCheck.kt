package xyz.robinjoon.flowbook.design.adapter.outbound.look

import com.helger.css.CSSSourceLocation
import com.helger.css.ICSSSourceLocationAware
import com.helger.css.decl.CSSDeclaration
import com.helger.css.decl.CSSSelector
import com.helger.css.decl.CSSStyleRule
import com.helger.css.decl.CascadingStyleSheet
import com.helger.css.decl.ICSSTopLevelRule
import com.helger.css.reader.CSSReader
import com.helger.css.reader.CSSReaderSettings
import com.helger.css.reader.errorhandler.CollectingCSSParseErrorHandler
import com.helger.css.reader.errorhandler.DoNothingCSSInterpretErrorHandler
import xyz.robinjoon.flowbook.design.domain.kit.LookRule
import xyz.robinjoon.flowbook.design.domain.kit.TokenKind

/** 부품의 CSS를 ph-css로 해석해 규칙, 선택자, 선언을 허용 목록과 견준다. 해석하지 못한 것은 모두 거절한다. */
internal class LookCssCheck(
    private val allowed: AllowedLook,
    tokens: Map<String, TokenKind>,
) {
    private val values = CssValueCheck(allowed, tokens)
    private val selectors = CssSelectorCheck(allowed)

    fun problems(css: String): List<LookProblem> {
        refused.find(css)?.let { return listOf(problemAt(css, it.range.first, LookRule.LOOK_BROKEN, it.value)) }
        val failures = mutableListOf<LookProblem>()
        val sheet = parsed(css, failures)
        if (sheet == null || failures.isNotEmpty()) return failures.ifEmpty { listOf(LookProblem(LookRule.LOOK_BROKEN, 1, 1, "")) }.take(1)
        // 해석기는 이 세 가지를 다른 규칙과 따로 둔다.
        val outside = sheet.hasImportRules() || sheet.hasNamespaceRules() || charset.containsMatchIn(css)
        return listOfNotNull(LookProblem(LookRule.SELECTOR_NOT_ALLOWED, 1, 1, "@").takeIf { outside }) + sheet.allRules.flatMap(::rule)
    }

    // 브라우저는 틀린 곳을 건너뛰고 이어서 읽는다. 건너뛴 결과가 우리가 본 것과 다를 수 있어 하나라도 틀리면 통째로 거절한다.
    private fun parsed(
        css: String,
        failures: MutableList<LookProblem>,
    ): CascadingStyleSheet? {
        val skipped = CollectingCSSParseErrorHandler()
        val settings =
            CSSReaderSettings()
                .setBrowserCompliantMode(false)
                .setUseSourceLocation(true)
                .setInterpretErrorHandler(DoNothingCSSInterpretErrorHandler())
                .setCustomErrorHandler(skipped)
                .setCustomExceptionHandler {
                    val token = it.currentToken?.next ?: it.currentToken
                    failures += LookProblem(LookRule.LOOK_BROKEN, token?.beginLine ?: 1, token?.beginColumn ?: 1, token?.image.orEmpty())
                }
        return CSSReader.readFromStringReader(css, settings).also {
            skipped.allParseErrors.forEach { error ->
                val token = error.firstSkippedToken
                failures += LookProblem(LookRule.LOOK_BROKEN, token?.beginLine ?: 1, token?.beginColumn ?: 1, token?.image.orEmpty())
            }
        }
    }

    private fun rule(rule: ICSSTopLevelRule): List<LookProblem> {
        if (rule !is CSSStyleRule) return listOf(at(rule, LookRule.SELECTOR_NOT_ALLOWED, "@"))
        if (rule.hasRules()) return listOf(at(rule, LookRule.SELECTOR_NOT_ALLOWED, "{"))
        val bare = rule.allSelectors.any { it.asCSSString == BARE_HOST }
        return rule.allSelectors.mapNotNull { selector(it, rule) } +
            rule.allDeclarations.mapNotNull { declaration(it) ?: hiding(it).takeIf { bare } }
    }

    private fun selector(
        selector: CSSSelector,
        rule: CSSStyleRule,
    ): LookProblem? = if (selectors.accepts(selector)) null else at(rule, LookRule.SELECTOR_NOT_ALLOWED, selector.asCSSString)

    private fun declaration(declaration: CSSDeclaration): LookProblem? {
        val property = declaration.property
        val kind = allowed.kindOf(property) ?: return at(declaration, LookRule.PROPERTY_NOT_ALLOWED, property)
        if (declaration.isImportant) return at(declaration, LookRule.VALUE_NOT_ALLOWED, "!important")
        return values.problem(property, kind, declaration.expressionAsCSSString)?.let { (rule, value) -> at(declaration, rule, value) }
    }

    private fun hiding(declaration: CSSDeclaration): LookProblem? {
        val value = declaration.expressionAsCSSString
        return if (allowed.hidesHost(
                declaration.property,
                value,
            )
        ) {
            at(declaration, LookRule.HOST_HIDDEN, "${declaration.property}: $value")
        } else {
            null
        }
    }

    private fun at(
        where: Any,
        rule: LookRule,
        value: String,
    ): LookProblem {
        val location: CSSSourceLocation? = (where as? ICSSSourceLocationAware)?.sourceLocation
        return LookProblem(rule, location?.firstTokenBeginLineNumber ?: 1, location?.firstTokenBeginColumnNumber ?: 1, value)
    }

    private companion object {
        const val BARE_HOST = ":host"
        val charset = Regex("@charset", RegexOption.IGNORE_CASE)

        // 해석기마다 다르게 읽을 수 있는 글자. 따옴표나 주석 안에 있어도 받지 않는다.
        val refused = Regex("[\\\\<\\p{Cc}&&[^\\n\\r\\t]]")
    }
}

internal fun problemAt(
    source: String,
    index: Int,
    rule: LookRule,
    value: String,
): LookProblem {
    val before = source.substring(0, index)
    return LookProblem(rule, before.count { it == '\n' } + 1, index - before.lastIndexOf('\n'), value)
}

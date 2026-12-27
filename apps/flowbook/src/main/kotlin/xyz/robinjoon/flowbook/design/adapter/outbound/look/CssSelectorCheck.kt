package xyz.robinjoon.flowbook.design.adapter.outbound.look

import com.helger.css.decl.CSSSelector
import com.helger.css.decl.CSSSelectorAttribute
import com.helger.css.decl.CSSSelectorMemberHost
import com.helger.css.decl.CSSSelectorMemberNot
import com.helger.css.decl.CSSSelectorMemberNth
import com.helger.css.decl.CSSSelectorMemberSlotted
import com.helger.css.decl.CSSSelectorSimpleMember
import com.helger.css.decl.ECSSSelectorCombinator
import com.helger.css.decl.ICSSSelectorMember

/** 부품 안에서만 통하는 선택자인지 본다. 아는 모양만 받고 나머지는 모두 거절한다. */
internal class CssSelectorCheck(
    private val allowed: AllowedLook,
) {
    fun accepts(selector: CSSSelector): Boolean {
        val members = selector.allMembers
        val end = members.indexOfFirst { it is CSSSelectorMemberSlotted || isPseudoElement(it) }
        return members.isNotEmpty() && (end < 0 || end == members.lastIndex) && members.all(::accepts)
    }

    private fun accepts(member: ICSSSelectorMember): Boolean =
        when (member) {
            is ECSSSelectorCombinator -> {
                member.getName().ifBlank { " " } in allowed.combinators
            }

            is CSSSelectorMemberHost -> {
                member.selector.allMembers.all { it is CSSSelectorAttribute && accepts(it) }
            }

            is CSSSelectorMemberSlotted -> {
                member.selector.asCSSString == "*"
            }

            is CSSSelectorMemberNth -> {
                !member.hasOfSelectors() &&
                    member.pseudoClass.getName().removePrefix(":") in allowed.nthPseudoClasses
            }

            is CSSSelectorMemberNot -> {
                member.allSelectors.all { inner -> inner.allMembers.all(::acceptsInNot) }
            }

            else -> {
                acceptsPart(member)
            }
        }

    private fun acceptsInNot(member: ICSSSelectorMember): Boolean = acceptsPart(member) && !isPseudoElement(member)

    private fun acceptsPart(member: ICSSSelectorMember): Boolean =
        when (member) {
            is CSSSelectorAttribute -> attribute(member)
            is CSSSelectorSimpleMember -> simple(member)
            else -> false
        }

    private fun attribute(member: CSSSelectorAttribute): Boolean =
        member.namespacePrefix.isNullOrEmpty() && member.caseSensitivityFlag == null &&
            (member.operator == null || member.operator?.getName() in allowed.attributeOperators)

    private fun simple(member: CSSSelectorSimpleMember): Boolean =
        when {
            member.isClass -> true
            member.isPseudo -> isPseudoElement(member) || member.value.removePrefix(":") in allowed.pseudoClasses
            member.isElementName -> member.value.lowercase() in allowed.htmlTags || member.value in allowed.svgTags
            else -> false
        }

    private fun isPseudoElement(member: ICSSSelectorMember): Boolean =
        member is CSSSelectorSimpleMember && member.value.startsWith("::") && member.value.removePrefix("::") in allowed.pseudoElements
}

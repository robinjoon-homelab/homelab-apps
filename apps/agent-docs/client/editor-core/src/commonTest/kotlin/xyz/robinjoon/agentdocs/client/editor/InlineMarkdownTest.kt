package xyz.robinjoon.agentdocs.client.editor

import kotlin.test.Test
import kotlin.test.assertEquals

class InlineMarkdownTest {
    private fun roundTrip(markdown: String) = InlineMarkdown.serialize(InlineMarkdown.parse(markdown))

    @Test
    fun readsMarksAsTheWebDoes() {
        val text = InlineMarkdown.parse("**굵게** *기울임* ~~취소~~ `코드` [링크](https://a.b)")
        assertEquals("굵게 기울임 취소 코드 링크", text.text)
        assertEquals(Marks.BOLD, text.bitsAt(0))
        assertEquals(Marks.ITALIC, text.bitsAt(3))
        assertEquals(Marks.STRIKE, text.bitsAt(7))
        assertEquals(Marks.CODE, text.bitsAt(10))
        assertEquals("https://a.b", text.hrefAt(13))
    }

    @Test
    fun writesCanonicalMarkdown() {
        assertEquals("**굵게** *기울임* ~~취소~~ `코드` [링크](https://a.b)", roundTrip("**굵게** *기울임* ~~취소~~ `코드` [링크](https://a.b)"))
        assertEquals("**[a](u)**", roundTrip("**[a](u)**"))
        assertEquals("줄<br>바꿈", roundTrip("줄<br/>바꿈"))
        assertEquals("`` a`b ``", InlineMarkdown.serialize(RichText.plain("a`b", Marks.CODE)))
    }

    @Test
    fun keepsLiteralMarkupReadable() {
        assertEquals("2 * 3", InlineMarkdown.serialize(RichText.plain("2 * 3")))
        assertEquals("\\*강조 아님\\*", InlineMarkdown.serialize(RichText.plain("*강조 아님*")))
        assertEquals("snake_case_name", roundTrip("snake_case_name"))
        assertEquals("\$a*b\$ 수식", InlineMarkdown.serialize(RichText.plain("\$a*b\$ 수식")))
    }

    @Test
    fun trimsAndTightensEmphasisWhenSaving() {
        val text = RichText.plain("  앞뒤 공백 ") + RichText.plain("굵게 ", Marks.BOLD)
        assertEquals("앞뒤 공백 **굵게**", InlineMarkdown.serialize(text))
    }

    @Test
    fun preservesStoredBytesWhenTheReaderSeesTheSameText() {
        val stored = "__밑줄__ 그대로 <BR> 와 *a*"
        val parsed = InlineMarkdown.parse(stored)
        assertEquals(stored, InlineMarkdown.serializePreserving(parsed, stored))
        assertEquals("다른 내용", InlineMarkdown.serializePreserving(RichText.plain("다른 내용"), stored))
    }

    @Test
    fun keepsSelectionEdgesWhenCopying() {
        assertEquals(" **b** ", InlineMarkdown.serializeKeepingEdges(RichText.plain(" ") + RichText.plain("b", Marks.BOLD) + RichText.plain(" ")))
    }

    @Test
    fun linkDestinationsWithSpacesAreBracketed() {
        val text = RichText.plain("문서", href = "doc:a b")
        assertEquals("[문서](<doc:a b>)", InlineMarkdown.serialize(text))
        assertEquals(text, InlineMarkdown.parse("[문서](<doc:a b>)"))
    }
}

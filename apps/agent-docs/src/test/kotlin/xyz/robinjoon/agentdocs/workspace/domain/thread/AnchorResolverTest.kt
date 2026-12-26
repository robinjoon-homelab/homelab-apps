package xyz.robinjoon.agentdocs.workspace.domain.thread

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock

class AnchorResolverTest {
    private val anchor = Anchor.Text(BlockId("para01"), 6, 11, "delay")

    @Test
    fun `a range stays where it was while the same text is there`() {
        assertThat(AnchorResolver.resolve(anchor, listOf(screen("Retry delay doubles")))).isEqualTo(AnchorResolution.Attached(6, 11))
    }

    @Test
    fun `a range follows its quote to the closest occurrence after the text around it changed`() {
        val edited = screen("Always retry, but the delay grows; the delay is capped")

        assertThat(AnchorResolver.resolve(anchor, listOf(edited))).isEqualTo(AnchorResolution.Attached(22, 27))
    }

    @Test
    fun `a range detaches when its quote or its block is gone`() {
        assertThat(AnchorResolver.resolve(anchor, listOf(screen("Retry once")))).isEqualTo(AnchorResolution.Detached)
        assertThat(AnchorResolver.resolve(anchor, emptyList())).isEqualTo(AnchorResolution.Detached)
    }

    @Test
    fun `a rewritten quote moves onto the new words and detaches only when all of it was removed`() {
        val anchored = "Retry delay doubles"

        assertThat(
            AnchorResolver.resolve(anchor, listOf(screen("Retry pause doubles")), anchored),
        ).isEqualTo(AnchorResolution.Attached(6, 11))
        assertThat(AnchorResolver.resolve(anchor, listOf(screen("Retry wait time doubles")), anchored))
            .isEqualTo(AnchorResolution.Attached(6, 15))
        assertThat(AnchorResolver.resolve(anchor, listOf(screen("Retry doubles")), anchored)).isEqualTo(AnchorResolution.Detached)
    }

    @Test
    fun `deleting the quote detaches it even when both sides changed in the same revision`() {
        val range = Anchor.Text(BlockId("para01"), 3, 8, "12345")

        assertThat(AnchorResolver.resolve(range, listOf(screen("Xx  yy!")), "xx 12345 yy"))
            .isEqualTo(AnchorResolution.Detached)
        assertThat(AnchorResolver.resolve(range, listOf(screen("Xx yy!")), "xx 12345 yy"))
            .isEqualTo(AnchorResolution.Detached)
    }

    @Test
    fun `a partial edit or a replacement stays between its independently edited neighbors`() {
        val range = Anchor.Text(BlockId("para01"), 3, 8, "12345")

        assertThat(AnchorResolver.resolve(range, listOf(screen("Xx 12-45 yy!")), "xx 12345 yy"))
            .isEqualTo(AnchorResolution.Attached(3, 8))
        assertThat(AnchorResolver.resolve(range, listOf(screen("Xx ninety yy!")), "xx 12345 yy"))
            .isEqualTo(AnchorResolution.Attached(3, 9))
    }

    @Test
    fun `the surviving part of a quote locates its edge when the adjacent context was erased`() {
        val middle = Anchor.Text(BlockId("para01"), 2, 7, "12345")
        val atEnd = Anchor.Text(BlockId("para01"), 7, 12, "12345")

        assertThat(AnchorResolver.resolve(middle, listOf(screen("XY1234CD")), "AB12345CD"))
            .isEqualTo(AnchorResolution.Attached(2, 6))
        assertThat(AnchorResolver.resolve(atEnd, listOf(screen("1234")), "prefix 12345"))
            .isEqualTo(AnchorResolution.Attached(0, 4))
        assertThat(AnchorResolver.resolve(middle, listOf(screen("XY234ZZ")), "AB12345CD"))
            .isEqualTo(AnchorResolution.Attached(2, 5))
    }

    @Test
    fun `a surviving quote outweighs an incidental character from the old context`() {
        val prefix = "예상 원가: "
        val quote = "1000원"
        val range = Anchor.Text(BlockId("para01"), prefix.length, prefix.length + quote.length, quote)

        assertThat(AnchorResolver.resolve(range, listOf(screen("100원")), prefix + quote))
            .isEqualTo(AnchorResolution.Attached(0, 4))
        val atStart = Anchor.Text(BlockId("para01"), 0, quote.length, quote)
        assertThat(AnchorResolver.resolve(atStart, listOf(screen("100원")), quote + " (단위: 원)"))
            .isEqualTo(AnchorResolution.Attached(0, 4))
        val repeatedPrefix = Anchor.Text(BlockId("para01"), 4, 10, "원가1000")
        assertThat(AnchorResolver.resolve(repeatedPrefix, listOf(screen("원가100")), "원가: 원가1000"))
            .isEqualTo(AnchorResolution.Attached(0, 5))
    }

    @Test
    fun `the middle of a long quote can survive even after both original ends disappeared`() {
        val quote = "1".repeat(100) + "234" + "5".repeat(100)
        val range = Anchor.Text(BlockId("para01"), 2, 2 + quote.length, quote)

        assertThat(AnchorResolver.resolve(range, listOf(screen("XY234ZZ")), "AB${quote}CD"))
            .isEqualTo(AnchorResolution.Attached(2, 5))
    }

    private fun screen(text: String): FlowDesignBlock = WorkspaceFixtures.screen("para01", text)
}

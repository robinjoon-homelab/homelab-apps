package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetId
import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException
import java.util.UUID

class MarkdownAssetReferencesTest {
    @ParameterizedTest
    @MethodSource("references")
    fun `images, drawings and links count wherever text is read`(
        markdown: String,
        expected: Set<String>,
    ) {
        assertThat(MarkdownAssetReferences.of(markdown)).isEqualTo(expected.map { AssetId(UUID.fromString(it)) }.toSet())
    }

    @ParameterizedTest
    @ValueSource(strings = ["![diagram](https://example.com/a.png)", "text\n![broken](asset:1234)"])
    fun `an image must point at an uploaded asset`(markdown: String) {
        assertThatThrownBy { MarkdownAssetReferences.of(markdown) }
            .isInstanceOf(InvalidDocumentException::class.java)
            .hasMessageContaining("upload the file first")
    }

    @Test
    fun `blocks without the text or ending they need are refused`() {
        assertThatThrownBy { MarkdownAssetReferences.of("$$\nx^2") }.hasMessageContaining("closing $$ line")
        assertThatThrownBy { MarkdownAssetReferences.of("> [!NOTE]") }.hasMessageContaining("at least one > line")
        assertThatThrownBy { MarkdownAssetReferences.of("text\n>") }.hasMessage("a quote needs text")
        assertThatThrownBy { MarkdownAssetReferences.of("```a,b\n```") }.hasMessageContaining("code language")
    }

    private companion object {
        const val A = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        const val B = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        const val C = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"

        @JvmStatic
        fun references(): List<Arguments> =
            listOf(
                Arguments.of("", emptySet<String>()),
                Arguments.of("[a](asset:$A) and [b](<asset:$B>)", setOf(A, B)),
                Arguments.of("# [a](asset:$A)\n- [x] [b](asset:$B)\n1. [c](asset:$C)", setOf(A, B, C)),
                Arguments.of("> [a](asset:$A)\n> [b](asset:$B)\n\n> [!NOTE]\n> [c](asset:$C)", setOf(A, B, C)),
                Arguments.of("> \\[!label](asset:$A)", setOf(A)),
                Arguments.of("| [a](asset:$A) | `x\\|` |\n| --- | --- |\n| ` | [b](asset:$B) ` |", setOf(A, B)),
                Arguments.of("![그림](asset:$A \"caption\")", setOf(A)),
                Arguments.of("![손그림](asset:$A \"excalidraw asset:$B\")", setOf(A, B)),
                Arguments.of("![그림](asset:$A \"Excalidraw asset:$B\")", setOf(A)),
                Arguments.of("`[code](asset:$A)` \\[escaped](asset:$B) $[math](asset:$C)$", emptySet<String>()),
                Arguments.of("```text\n[code](asset:$A)\n```\n$$\n[math](asset:$B)\n$$\n[c](asset:$C)", setOf(C)),
                Arguments.of("~~~\n```\n[code](asset:$A)", emptySet<String>()),
                Arguments.of("an unclosed ` here\n\n[a](asset:$A) `", setOf(A)),
                Arguments.of("[a](asset:$A \"title\") [b](asset:not-an-id) [c](https://example.com/asset:$C)", emptySet<String>()),
                Arguments.of("<!-- b:imag01 h:0011aabb -->\n![a](asset:$A)", setOf(A)),
                Arguments.of("<!-- b:tabl01 h:0 cols:c001 -->\n| <!--r:r001-->[b](asset:$B) |\n| --- |", setOf(B)),
            )
    }
}

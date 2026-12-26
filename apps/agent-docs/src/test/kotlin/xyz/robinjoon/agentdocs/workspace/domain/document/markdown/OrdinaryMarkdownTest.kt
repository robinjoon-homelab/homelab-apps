package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class OrdinaryMarkdownTest {
    private val example = "```markdown\n<!-- b:exam01 h:0011aabb -->\n본문\n```"
    private val body =
        """
        <!-- b:head01 h:11111111 -->
        # 제목

        <!-- b:list01 h:22222222 -->
        - 하나
        <!-- b:list02 h:33333333 -->
        - 둘

        <!-- b:tabl01 h:44444444 cols:colm01,colm02 -->
        | <!--r:row001-->A | B |
        | --- | --- |

        <!-- b:code01 h:55555555 -->
        """.trimIndent() + "\n" + example

    @Test
    fun `plain text drops the annotation before each block and keeps the ones a code example shows`() {
        assertThat(OrdinaryMarkdown.withoutAnnotations(body))
            .isEqualTo("# 제목\n\n- 하나\n- 둘\n\n| <!--r:row001-->A | B |\n| --- | --- |\n\n$example")
        assertThat(OrdinaryMarkdown.blockCount(body)).isEqualTo(5)
    }

    @Test
    fun `an empty document has no blocks`() {
        assertThat(OrdinaryMarkdown.withoutAnnotations("")).isEmpty()
        assertThat(OrdinaryMarkdown.blockCount("")).isZero()
    }
}

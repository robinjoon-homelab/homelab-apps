package xyz.robinjoon.agentdocs.client.ui.document

import kotlin.test.Test
import kotlin.test.assertEquals
import xyz.robinjoon.agentdocs.client.ui.document

class DocumentMetaTest {
    @Test
    fun `fields left alone keep what changed elsewhere and edited ones win`() {
        val before = document()
        val opened = DocumentMeta.of(before)
        val current = before.copy(
            summary = before.summary.copy(title = "다른 제목", path = "moved/doc"), status = "in_review", tags = listOf("다른태그"),
        )

        assertEquals(current, opened.applyTo(current, opened), "nothing was edited")
        assertEquals(
            DocumentMeta("내 제목", "moved/doc", "confirmed", listOf("다른태그")),
            DocumentMeta.of(opened.copy(title = "내 제목", status = "confirmed").applyTo(current, opened)),
        )
        assertEquals(
            DocumentMeta("다른 제목", "mine", "in_review", listOf("내태그")),
            DocumentMeta.of(opened.copy(path = "mine", tags = listOf("내태그")).applyTo(current, opened)),
        )
    }
}

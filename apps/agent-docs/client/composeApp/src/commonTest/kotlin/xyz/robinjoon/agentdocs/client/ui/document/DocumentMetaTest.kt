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

    @Test
    fun `an edited field that changed elsewhere to another value overlaps`() {
        val opened = DocumentMeta("제목", "guides/doc", "draft", listOf("하나"))
        val edited = opened.copy(title = "내 제목", tags = listOf("둘"))

        assertEquals(emptyList(), edited.overlaps(opened, opened))
        assertEquals(emptyList(), edited.overlaps(opened.copy(path = "moved", status = "confirmed"), opened), "left alone here")
        assertEquals(emptyList(), edited.overlaps(opened.copy(title = "내 제목"), opened), "already what was asked for")
        assertEquals(listOf("제목 남의 제목", "태그 없음"), edited.overlaps(opened.copy(title = "남의 제목", tags = emptyList()), opened))
        assertEquals(listOf("경로 b", "상태 확정"),
            opened.copy(path = "a", status = "in_review").overlaps(opened.copy(path = "b", status = "confirmed"), opened))
    }
}

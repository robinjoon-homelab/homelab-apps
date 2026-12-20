package xyz.robinjoon.agentdocs.client.editor.media

import kotlin.test.*

private data class PreviewLine(val kind: String, val text: String)

private fun previewLines(html: String): List<PreviewLine> = buildList {
    fun visit(node: HtmlBox, parent: String) {
        if (node.css["display"] == "none") return
        if (node.tag == "#text") add(PreviewLine(parent,node.text))
        node.children.forEach { visit(it,node.tag) }
    }
    visit(parseMediaHtml(html),"p")
}

class MediaMockupTest {
    @Test
    fun rendersTextWithoutScriptsExternalResourcesOrActions() {
        val html = """<head><style>body{}</style></head><h1>제목</h1><script>alert(1)</script>
            <iframe src="https://example.org">비공개</iframe><button onclick="send()">가져오기</button>
            <img src="https://example.org"><p>1 &lt; 2</p>"""
        assertEquals(listOf(PreviewLine("h1", "제목"), PreviewLine("button", "가져오기"), PreviewLine("p", "1 < 2")), previewLines(html))
        assertTrue(previewLines("<script>미완성").isEmpty())
    }
}

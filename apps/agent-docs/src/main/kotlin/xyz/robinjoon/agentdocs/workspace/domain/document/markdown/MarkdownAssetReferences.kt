package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetId
import xyz.robinjoon.agentdocs.workspace.domain.document.InlineMarkdown
import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException
import java.util.UUID

// 댓글과 저장된 일반 문서 본문이 가리키는 첨부를 찾는다. 이미지, 손그림의 SVG와 장면, 링크를 센다. 링크 문법은 블록
// 하나를 넘어 이어지지 않으므로 줄을 블록으로 묶어 읽는다. 코드와 수식 안에 적은 주소는 세지 않는다. 형식이 어긋난
// 블록은 InvalidDocumentException으로 거절한다.
class MarkdownAssetReferences private constructor(
    markdown: String,
) {
    private val lines = markdown.replace("\r\n", "\n").split('\n')
    private val found = LinkedHashSet<AssetId>()
    private var index = 0

    private fun read(): Set<AssetId> {
        while (index < lines.size) {
            readNext()
        }
        return found.toSet()
    }

    private fun readNext() {
        val line = lines[index]
        val trimmed = line.trim()
        val fence = fencePattern.matchEntire(trimmed)?.groupValues
        when {
            trimmed.isEmpty() || Annotation.parse(trimmed) != null -> index++
            trimmed == MATH_FENCE -> skipMath()
            fence != null -> skipCode(fence[1], fence[2])
            startsTable(index) -> readTable()
            calloutPattern.matches(trimmed) -> readCallout(trimmed)
            trimmed.startsWith(">") -> readQuote()
            trimmed.startsWith("![") -> readImage(trimmed)
            isSingleLine(line) -> collect(lines[index++])
            else -> collect(paragraphLines().joinToString(" "))
        }
    }

    private fun collect(inline: String) {
        // 인용문은 콜아웃 표시로 읽히지 않게 앞의 [!를 이스케이프해 저장한다.
        found += InlineMarkdown.assetIds(if (inline.startsWith("\\[!")) inline.drop(1) else inline)
    }

    private fun skipMath() {
        val close = (index + 1 until lines.size).firstOrNull { lines[it].trim() == MATH_FENCE }
        index = 1 + (close ?: throw InvalidDocumentException("display math needs a closing $$ line"))
    }

    private fun skipCode(
        fence: String,
        language: String,
    ) {
        if (!languagePattern.matches(language)) {
            throw InvalidDocumentException("code language must be up to 30 letters, digits, or + # . _ -")
        }
        index++
        while (index < lines.size && !closes(lines[index].trim(), fence)) index++
        index++
    }

    private fun closes(
        line: String,
        fence: String,
    ): Boolean = line.length >= fence.length && line.all { it == fence.first() }

    private fun readTable() {
        TableCells.of(lines[index]).forEach(::collect)
        index += 2
        while (index < lines.size && TableCells.isRow(lines[index])) TableCells.of(lines[index++]).forEach(::collect)
    }

    private fun readCallout(line: String) {
        index++
        val text = quotedLines().joinToString(LINE_BREAK)
        if (text.isBlank()) throw InvalidDocumentException("a $line callout needs at least one > line of text below it")
        collect(text)
    }

    private fun readQuote() {
        val text = quotedLines().joinToString(LINE_BREAK)
        if (text.isEmpty()) throw InvalidDocumentException("a quote needs text")
        collect(text)
    }

    private fun quotedLines(): List<String> {
        val quoted =
            lines
                .subList(index, lines.size)
                .asSequence()
                .map(String::trim)
                .takeWhile { it.startsWith(">") }
                .toList()
        index += quoted.size
        return quoted.map { it.removePrefix(">").trim() }.filter(String::isNotEmpty)
    }

    private fun readImage(line: String) {
        val match =
            imagePattern.matchEntire(line) ?: throw InvalidDocumentException(
                "images must reference an uploaded asset as ![alt](asset:ID \"caption\"); upload the file first and use its asset id",
            )
        index++
        found += AssetId(UUID.fromString(match.groupValues[1]))
        drawingScene.matchEntire(match.groupValues[2])?.let { found += AssetId(UUID.fromString(it.groupValues[1])) }
    }

    private fun paragraphLines(): List<String> {
        val collected = arrayListOf(lines[index++].trim())
        while (index < lines.size && !startsBlock(lines[index])) collected += lines[index++].trim()
        return collected
    }

    private fun startsBlock(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.isEmpty() || trimmed == MATH_FENCE || Annotation.parse(trimmed) != null || fencePattern.matches(trimmed) ||
            startsTable(index) || trimmed.startsWith(">") || trimmed.startsWith("![") || isSingleLine(line)
    }

    private fun startsTable(at: Int): Boolean =
        TableCells.isRow(lines[at]) && lines.getOrNull(at + 1)?.let(TableCells::isDelimiterRow) == true

    // 제목, 구분선, 목록 항목은 한 줄이 한 블록이다.
    private fun isSingleLine(line: String): Boolean = singleLinePattern.matches(line)

    companion object {
        private const val LINE_BREAK = "<br>"
        private const val MATH_FENCE = "$$"
        private const val ASSET_ID = "([0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})"
        private val fencePattern = Regex("(`{3,}|~{3,})\\s*([^\\s`]*)\\s*")
        private val languagePattern = Regex("[A-Za-z0-9+#._-]{0,30}")
        private val calloutPattern = Regex(">\\s*\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]\\s*")
        private val singleLinePattern =
            Regex("\\s{0,3}#{1,6}\\s+\\S.*|\\s{0,3}(-{3,}|\\*{3,}|_{3,})\\s*|\\s*([-*+]|\\d+[.)])\\s+.*")
        private val imagePattern = Regex("!\\[(?:\\\\.|[^\\]\\\\])*]\\(asset:$ASSET_ID(?:\\s+\"((?:\\\\.|[^\"\\\\])*)\")?\\)")
        private val drawingScene = Regex("excalidraw asset:$ASSET_ID")

        fun of(markdown: String): Set<AssetId> = MarkdownAssetReferences(markdown).read()
    }
}

// GFM 표의 줄을 이스케이프하지 않은 |로 나눈 칸이다.
private object TableCells {
    private val delimiterCell = Regex(":?-+:?")
    private val unescapedPipe = Regex("(?<!\\\\)\\|")

    fun isRow(line: String): Boolean = line.trimStart().startsWith("|")

    fun isDelimiterRow(line: String): Boolean = isRow(line) && of(line).all(delimiterCell::matches)

    fun of(line: String): List<String> {
        val inner = line.trim().removePrefix("|").let { if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it }
        return inner.split(unescapedPipe).map { it.trim().replace("\\|", "|") }
    }
}

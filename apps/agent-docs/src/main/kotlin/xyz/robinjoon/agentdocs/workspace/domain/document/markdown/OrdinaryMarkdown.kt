package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

// 저장된 일반 문서 본문이다. 이미 마크다운이므로 블록으로 되살리지 않고 글로만 다룬다.
object OrdinaryMarkdown {
    private val fence = Regex("(`{3,}|~{3,})[^`]*")

    fun withoutAnnotations(body: String): String {
        val annotations = annotationLines(body)
        return body.lineSequence().filterIndexed { index, _ -> index !in annotations }.joinToString("\n")
    }

    // 블록마다 주석이 하나씩 앞에 있다.
    fun blockCount(body: String): Int = annotationLines(body).size

    // 코드 블록 안에 예시로 적은 주석은 본문이므로 세지 않는다.
    private fun annotationLines(body: String): Set<Int> {
        var open: String? = null
        return body
            .lineSequence()
            .map(String::trim)
            .withIndex()
            .filter { (_, line) ->
                val outside = open == null
                open = fenceAfter(line, open)
                outside && Annotation.parse(line) != null
            }.mapTo(HashSet()) { it.index }
    }

    // 이 줄을 지난 뒤 열려 있는 코드 블록의 울타리다. 열려 있지 않으면 null이다.
    private fun fenceAfter(
        line: String,
        open: String?,
    ): String? {
        if (open == null) return fence.matchEntire(line)?.groupValues?.get(1)
        return open.takeUnless { line.length >= it.length && line.all { char -> char == it.first() } }
    }
}

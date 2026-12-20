package xyz.robinjoon.agentdocs.client.ui.navigation

import xyz.robinjoon.agentdocs.client.ClientSummary

/**
 * Sidebar tree from document paths, the web's buildPathTree: the leading segments of a path are the parent
 * document, so a node holds the document at its path and the documents under it. A node without a document
 * is a folder left from before parents were documents.
 */
data class PathNode(
    val name: String,
    val path: String,
    val document: ClientSummary?,
    val children: List<PathNode>,
) {
    val label: String get() = document?.title?.takeIf { it.isNotBlank() } ?: name
}

private class MutableNode(val name: String, val path: String) {
    var document: ClientSummary? = null
    val children = mutableListOf<MutableNode>()
}

fun buildPathTree(documents: List<ClientSummary>): List<PathNode> {
    val roots = mutableListOf<MutableNode>()
    for (document in documents) {
        val segments = document.path.split('/').filter { it.isNotEmpty() }
        var level = roots
        var node: MutableNode? = null
        segments.forEachIndexed { index, segment ->
            val path = segments.subList(0, index + 1).joinToString("/")
            node = level.firstOrNull { it.name == segment } ?: MutableNode(segment, path).also { level.add(it) }
            level = node!!.children
        }
        node?.document = document
    }
    return sortTree(roots)
}

private fun sortTree(nodes: List<MutableNode>): List<PathNode> = nodes
    .sortedWith(compareByDescending<MutableNode> { it.children.isNotEmpty() }.thenBy { it.name })
    .map { PathNode(it.name, it.path, it.document, sortTree(it.children)) }

/** The parent document's path, or null at the top of the space. */
fun parentPath(path: String): String? = path.lastIndexOf('/').takeIf { it >= 0 }?.let { path.substring(0, it) }

/** Every ancestor path of [path], nearest last: a/b/c gives a and a/b. */
fun ancestorPaths(path: String): List<String> {
    val segments = path.split('/').filter { it.isNotEmpty() }
    return (1 until segments.size).map { segments.subList(0, it).joinToString("/") }
}

private val SEGMENT = Regex("[0-9A-Za-z가-힣._-]{1,80}")
private val DISALLOWED = Regex("[^0-9A-Za-z가-힣._-]+")

/** A path for a new document from its title and parent, used when the path field is left empty. */
fun suggestedPath(title: String, parent: String?): String {
    val leaf = title.trim().replace(DISALLOWED, "-").trim('-').take(80).ifEmpty { "새-문서" }
    return if (parent.isNullOrBlank()) leaf else "${parent.trim('/')}/$leaf"
}

/**
 * Null when [path] is valid on the server, otherwise the reason to show under the field: segments of Hangul,
 * Latin letters, digits and . _ -, 1 to 80 characters each, at most 10 segments and 300 characters.
 */
fun pathProblem(path: String): String? {
    val segments = path.split('/')
    return when {
        path.isBlank() -> "경로를 입력하세요."
        path.length > 300 -> "경로는 300자까지 쓸 수 있습니다."
        segments.size > 10 -> "경로는 10단계까지 쓸 수 있습니다."
        segments.any { it.isEmpty() } -> "경로가 /로 시작하거나 끝나거나 빈 단계를 가질 수 없습니다."
        segments.any { !SEGMENT.matches(it) } -> "각 단계는 한글·영문·숫자와 . _ -로 1~80자여야 합니다."
        else -> null
    }
}

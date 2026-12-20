package xyz.robinjoon.agentdocs.client.ui.history

import xyz.robinjoon.agentdocs.client.editor.EditorBlock
import xyz.robinjoon.agentdocs.client.ui.document.sameContent

enum class Change { SAME, ADDED, REMOVED, CHANGED }

data class DiffEntry(val change: Change, val before: EditorBlock?, val after: EditorBlock?) {
    val block: EditorBlock get() = after ?: checkNotNull(before)
}

/**
 * Block-level comparison of two revisions by block id, in the newer order. Removed blocks stay where they
 * were, right after the block that preceded them in the older revision.
 */
fun diffBlocks(before: List<EditorBlock>, after: List<EditorBlock>): List<DiffEntry> {
    val beforeById = before.associateBy { it.id }
    val afterIds = after.map { it.id }.toSet()
    val entries = after.map { block ->
        val old = beforeById[block.id]
        when {
            old == null -> DiffEntry(Change.ADDED, null, block)
            sameContent(old, block) -> DiffEntry(Change.SAME, old, block)
            else -> DiffEntry(Change.CHANGED, old, block)
        }
    }.toMutableList()
    var anchor: String? = null
    for (block in before) {
        if (block.id in afterIds) {
            anchor = block.id
            continue
        }
        val at = anchor?.let { id -> entries.indexOfLast { it.block.id == id } + 1 } ?: 0
        entries.add(at, DiffEntry(Change.REMOVED, block, null))
        anchor = block.id
    }
    return entries
}

fun List<DiffEntry>.changedCount(): Int = count { it.change != Change.SAME }

/** 웹과 같이 공통 양끝은 남긴 채 가운데만 유니코드 문자 단위로 비교한다. */
internal fun inlineChanges(before: String, after: String): List<Pair<String, Boolean?>> {
    val left = characters(before)
    val right = characters(after)
    var start = 0
    var end = 0
    val limit = minOf(left.size, right.size)
    while (start < limit && left[start] == right[start]) start++
    while (end < limit - start && left[left.lastIndex - end] == right[right.lastIndex - end]) end++
    return buildList {
        if (start > 0) add(left.take(start).joinToString("") to null)
        addAll(compareTokens(left.subList(start, left.size - end), right.subList(start, right.size - end)))
        if (end > 0) add(left.takeLast(end).joinToString("") to null)
    }
}

private fun characters(text: String) = buildList {
    var i = 0
    while (i < text.length) {
        val start = i++
        if (text[start].isHighSurrogate() && text.getOrNull(i)?.isLowSurrogate() == true) i++
        add(text.substring(start, i))
    }
}

fun wordDiff(before: String, after: String) = compareTokens(tokenize(before), tokenize(after))

private fun compareTokens(a: List<String>, b: List<String>): List<Pair<String, Boolean?>> {
    if (a.isEmpty() && b.isEmpty()) return emptyList()
    if (a.isEmpty()) return listOf(b.joinToString("") to true)
    if (b.isEmpty()) return listOf(a.joinToString("") to false)
    if (a.size.toLong() * b.size > 250_000) return listOf(a.joinToString("") to false, b.joinToString("") to true)
    val lcs = Array(a.size + 1) { IntArray(b.size + 1) }
    for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
        lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
    }
    val runs = mutableListOf<Pair<String, Boolean?>>()
    fun push(text: String, kind: Boolean?) {
        val last = runs.lastOrNull()
        if (last != null && last.second == kind) runs[runs.lastIndex] = (last.first + text) to kind else runs += text to kind
    }
    var i = 0
    var j = 0
    while (i < a.size && j < b.size) {
        when {
            a[i] == b[j] -> { push(a[i], null); i++; j++ }
            lcs[i + 1][j] >= lcs[i][j + 1] -> { push(a[i], false); i++ }
            else -> { push(b[j], true); j++ }
        }
    }
    while (i < a.size) push(a[i++], false)
    while (j < b.size) push(b[j++], true)
    return runs
}

/** Splits into words keeping the whitespace that follows each, so runs join back into the original text. */
private fun tokenize(text: String): List<String> = Regex("\\S+\\s*|\\s+").findAll(text).map { it.value }.toList()

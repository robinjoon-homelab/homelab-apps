package xyz.robinjoon.agentdocs.client.ui.history

import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.*
import xyz.robinjoon.agentdocs.client.ui.document.plainText

internal expect fun historyBoundary(date: String, end: Boolean): String

internal data class HistoryPeriod(val actor: String? = null, val start: String = "", val end: String = "") {
    val from get() = start.takeIf { it.isNotEmpty() }?.let { historyBoundary(it, false) }
    val to get() = end.takeIf { it.isNotEmpty() }?.let { historyBoundary(it, true) }
}

internal data class HistoryRange(val from: Long, val to: Long? = null)

internal fun defaultRevision(items: List<ClientRevision>, current: Long, requested: Long?): Long? =
    requested?.takeIf { n -> items.any { it.revision == n } }
        ?: items.map { it.revision }.filter { it < current }.maxOrNull()
        ?: items.firstOrNull()?.revision

internal fun togglePair(pair: List<Long>, pick: Long) = if (pick in pair) pair - pick else (pair + pick).takeLast(2)

internal fun comparisonRange(pair: List<Long>?, reply: Long?, selected: Long?): HistoryRange? = when {
    pair != null -> if (pair.size == 2) HistoryRange(pair.min(), pair.max()) else null
    reply != null && reply > 0 -> HistoryRange(maxOf(1, reply - 1), reply)
    selected != null -> HistoryRange(selected)
    else -> null
}

internal data class HistoryRow(val block: EditorBlock, val change: ClientBlockDiff?, val previous: EditorBlock?) {
    val restorable get() = previous != null && change?.change in setOf("modified", "removed")
}

internal class HistoryComparison(val diff: ClientDiff, before: List<EditorBlock>, after: List<EditorBlock>) {
    private val prior = before.associateBy { it.id }
    private val changes = diff.changes.associateBy { it.blockId }
    // 삭제한 블록은 이전 순서에서 살아 있는 가장 가까운 앞 블록 뒤에 붙인다.
    val rows = buildList {
        val present = after.mapTo(mutableSetOf()) { it.id }
        val removed = mutableMapOf<String?, MutableList<HistoryRow>>()
        var anchor: String? = null
        for (block in before) {
            if (block.id in present) {
                anchor = block.id
            } else {
                val change = changes[block.id] ?: ClientBlockDiff(block.id, "removed", block, null, emptyList())
                removed.getOrPut(anchor) { mutableListOf() }.add(HistoryRow(change.before ?: block, change, block))
            }
        }
        addAll(removed[null].orEmpty())
        after.forEach { block ->
            add(HistoryRow(block, changes[block.id], prior[block.id]))
            addAll(removed[block.id].orEmpty())
        }
    }

    fun detached(threads: List<ClientThread>) = threads.count { thread ->
        val anchor = thread.anchor
        val id = anchor.blockId
        if (thread.detached || thread.status == "resolved" || anchor.kind == "document" || id !in changes) return@count false
        val block = prior[id] ?: return@count true
        when (anchor.kind) {
            "text" -> !visibleText(block).contains(anchor.quote.orEmpty())
            "cell" -> {
                val table = DocBlock.decode(block).body as? Body.Table ?: return@count true
                table.columns.none { it.id == anchor.columnId } || table.rows.none { it.id == anchor.rowId }
            }
            else -> false
        }
    }
}

internal fun visibleText(block: EditorBlock) = when (val body = DocBlock.decode(block).body) {
    is Body.Text -> body.rich.text
    is Body.Code -> body.code
    else -> plainText(block)
}

internal suspend fun ClientStore.compareHistory(id: String, range: HistoryRange, local: Boolean): HistoryComparison {
    val before = snapshot(id, range.from).blocks
    val target = range.to?.let { snapshot(id, it) } ?: open(id)
    val diff = if (!local) diff(id, range.from, range.to) else {
        val changes = diffBlocks(before, target.blocks).mapNotNull {
            val marker = when (it.change) {
                Change.ADDED -> "added"
                Change.REMOVED -> "removed"
                Change.CHANGED -> "modified"
                Change.SAME -> return@mapNotNull null
            }
            ClientBlockDiff(it.block.id, marker, it.before, it.after, emptyList())
        }
        ClientDiff(range.from, target.revision, "", changes)
    }
    return HistoryComparison(diff, before, target.blocks)
}

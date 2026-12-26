package xyz.robinjoon.agentdocs.client.ui.history

import kotlinx.serialization.json.JsonObject
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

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

internal data class HistoryRow(val block: JsonObject, val change: ClientBlockDiff?, val previous: JsonObject?) {
    val restorable get() = previous != null && change?.change in setOf("modified", "removed")
}

internal class HistoryComparison(val diff: ClientDiff, before: FlowBlocks, after: FlowBlocks) {
    private val prior = before.associateBy { it.flowId }
    private val changes = diff.changes.associateBy { it.blockId }
    // 삭제한 블록은 이전 순서에서 살아 있는 가장 가까운 앞 블록 뒤에 붙인다.
    val rows = buildList {
        val present = after.mapTo(mutableSetOf()) { it.flowId }
        val removed = mutableMapOf<String?, MutableList<HistoryRow>>()
        var anchor: String? = null
        for (block in before) {
            if (block.flowId in present) {
                anchor = block.flowId
            } else {
                val change = changes[block.flowId] ?: ClientBlockDiff(block.flowId, "removed", block, null)
                removed.getOrPut(anchor) { mutableListOf() }.add(HistoryRow(change.before ?: block, change, block))
            }
        }
        addAll(removed[null].orEmpty())
        after.forEach { block ->
            add(HistoryRow(block, changes[block.flowId], prior[block.flowId]))
            addAll(removed[block.flowId].orEmpty())
        }
    }

    fun detached(threads: List<ClientThread>) = threads.count { thread ->
        val anchor = thread.anchor
        val id = anchor.blockId
        !thread.detached && thread.status != "resolved" && id in changes && id !in prior
    }
}

/** The words a flow block shows in a list: its name or label. */
internal fun blockText(block: JsonObject) = block.str("name").ifEmpty { block.str("label") }

internal suspend fun ClientStore.compareHistory(id: String, range: HistoryRange): HistoryComparison {
    val before = snapshot(id, range.from).blocks
    val after = (range.to?.let { snapshot(id, it) } ?: open(id)).blocks
    return HistoryComparison(diff(id, range.from, range.to), before, after)
}

package xyz.robinjoon.agentdocs.client.ui.document

import xyz.robinjoon.agentdocs.client.editor.EditorBlock

/** Which side a conflict choice keeps: the local input or the server's current content. */
enum class Side { MINE, THEIRS }

/** A block both sides changed differently since the base, or one deleted while the other edited. */
data class BlockConflict(
    val id: String,
    val base: EditorBlock?,
    val mine: EditorBlock?,
    val theirs: EditorBlock?,
)

/**
 * Three-way merge of block lists, the same rule the web uses after a stale save (409) or a remote change:
 * a block changed on one side only follows that side, a block added on one side stays after the block that
 * now precedes it, and a block changed on both sides becomes a [BlockConflict] the user decides.
 */
class BlockMerge internal constructor(
    private val resolved: Map<String, EditorBlock?>,
    val conflicts: List<BlockConflict>,
    private val mineOrder: List<String>,
    private val theirsOrder: List<String>,
    /** Both sides reordered the shared blocks differently; the user picks one order. */
    val orderConflict: Boolean,
    /** The order used when there is no order conflict: whichever side reordered, else the server's. */
    val defaultOrder: Side,
) {
    val clean: Boolean get() = conflicts.isEmpty() && !orderConflict

    fun conflictIds(): Set<String> = conflicts.map { it.id }.toSet()

    /** The merged body. Every conflict id must have a choice; a missing one keeps the server's content. */
    fun apply(choices: Map<String, Side> = emptyMap(), order: Side = defaultOrder): List<EditorBlock> {
        val chosen = HashMap<String, EditorBlock?>(resolved)
        for (conflict in conflicts) {
            chosen[conflict.id] = if (choices[conflict.id] == Side.MINE) conflict.mine else conflict.theirs
        }
        val skeleton = if (order == Side.MINE) mineOrder else theirsOrder
        val other = if (order == Side.MINE) theirsOrder else mineOrder
        val result = skeleton.filter { chosen[it] != null }.toMutableList()
        val placed = result.toMutableSet()
        // Blocks only the other side has go right after the nearest block before them on that side.
        var anchor: String? = null
        for (id in other) {
            if (chosen[id] != null && id !in placed) {
                val at = if (anchor == null) 0 else result.indexOf(anchor) + 1
                result.add(at, id)
                placed += id
            }
            if (id in placed) anchor = id
        }
        return result.map { checkNotNull(chosen[it]) }
    }
}

fun mergeBlocks(base: List<EditorBlock>, mine: List<EditorBlock>, theirs: List<EditorBlock>): BlockMerge {
    val baseById = base.associateBy { it.id }
    val mineById = mine.associateBy { it.id }
    val theirsById = theirs.associateBy { it.id }
    val ids = LinkedHashSet<String>().apply {
        mine.forEach { add(it.id) }
        theirs.forEach { add(it.id) }
        base.forEach { add(it.id) }
    }
    val resolved = HashMap<String, EditorBlock?>()
    val conflicts = mutableListOf<BlockConflict>()
    for (id in ids) {
        val b = baseById[id]
        val m = mineById[id]
        val t = theirsById[id]
        val mineChanged = !sameContent(b, m)
        val theirsChanged = !sameContent(b, t)
        when {
            !mineChanged -> resolved[id] = t
            !theirsChanged -> resolved[id] = m
            sameContent(m, t) -> resolved[id] = m
            else -> conflicts += BlockConflict(id, b, m, t)
        }
    }
    val mineIds = mine.map { it.id }
    val theirsIds = theirs.map { it.id }
    val common = baseById.keys.filter { it in mineById && it in theirsById }.toSet()
    val baseRel = base.map { it.id }.filter { it in common }
    val mineRel = mineIds.filter { it in common }
    val theirsRel = theirsIds.filter { it in common }
    val mineReordered = mineRel != baseRel
    val theirsReordered = theirsRel != baseRel
    return BlockMerge(
        resolved = resolved,
        conflicts = conflicts,
        mineOrder = mineIds,
        theirsOrder = theirsIds,
        orderConflict = mineReordered && theirsReordered && mineRel != theirsRel,
        defaultOrder = if (mineReordered && !theirsReordered) Side.MINE else Side.THEIRS,
    )
}

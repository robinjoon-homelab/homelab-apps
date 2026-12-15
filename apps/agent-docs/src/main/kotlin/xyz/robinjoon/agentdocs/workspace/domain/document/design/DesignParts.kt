package xyz.robinjoon.agentdocs.workspace.domain.document.design

private typealias PartPath = List<Map<String, String>>

/** Keep vertex coordinates first for clients that use the first result as a patch target. */
class DesignParts(
    private val occurrence: DesignOccurrence,
    private val scene: DesignScene,
) {
    private val changes = scene.detailChanges(occurrence.target).toList()

    fun rows(): Sequence<Map<String, Any>> =
        sequence {
            if (occurrence.node["kind"] == "vector") {
                for (vertex in DesignVertices(occurrence, scene).rows()) {
                    yield(mapOf("parts" to vertex.path.parts(), "x" to vertex.x, "y" to vertex.y))
                }
            }
            yieldAll(children(occurrence.node, emptyList()))
        }

    private fun children(
        parent: DesignFields,
        path: PartPath,
    ): Sequence<Map<String, Any>> =
        sequence {
            for (name in collections(path.lastOrNull()?.get("collection"))) {
                for (item in members(parent, path, name)) {
                    val id = item["id"] as? String ?: continue
                    val address = path + mapOf("collection" to name, "id" to id)
                    yield(mapOf("parts" to address))
                    yieldAll(children(item, address))
                }
            }
        }

    private fun collections(parent: String?): List<String> =
        when (parent) {
            null -> listOf("fills", "strokes", "effects", "contours", "segments", "regions", "paragraphs", "runs", "textFills")
            "regions" -> listOf("fills")
            "fills", "paint", "textFills" -> listOf("stops")
            "strokes" -> listOf("paint")
            "paragraphs" -> listOf("runs", "textFills")
            "runs" -> listOf("textFills")
            else -> emptyList()
        }

    private fun members(
        parent: DesignFields,
        path: PartPath,
        name: String,
    ): List<DesignFields> {
        val raw = collection(parent, name, path.isEmpty())
        val items = if (raw is DesignFields) mutableListOf(raw) else raw.objects().toMutableList()
        for (change in changes) apply(items, path, name, change)
        return items
    }

    private fun apply(
        items: MutableList<DesignFields>,
        path: PartPath,
        name: String,
        change: DesignFields,
    ) {
        if (change["op"] == "detailInsert") {
            if (change["parents"].objects() == path && change["collection"] == name) {
                place(items, change["item"] as? DesignFields, change["at"])
            }
            return
        }
        val parts = change["parts"].objects()
        if (parts.lastOrNull()?.get("collection") == name && parts.dropLast(1) == path) {
            update(items, parts.last()["id"], change)
        }
    }

    private fun update(
        items: MutableList<DesignFields>,
        id: Any?,
        change: DesignFields,
    ) {
        val index = items.indexOfFirst { it["id"] == id }
        if (index < 0) return
        when (change["op"]) {
            "detailRemove" -> {
                items.removeAt(index)
            }

            "detailMove" -> {
                place(items, items.removeAt(index), change["at"])
            }

            "detailSet", "detailMask" -> {
                val key = change["field"] as? String ?: return
                items[index] = items[index].stringFields() + (key to change["value"])
            }
        }
    }

    private fun place(
        items: MutableList<DesignFields>,
        item: DesignFields?,
        position: Any?,
    ) {
        if (item == null) return
        val at = position.stringFields()
        val sibling = items.indexOfFirst { it["id"] == (at["before"] ?: at["after"]) }
        val index =
            when {
                at["edge"] == "first" -> 0
                sibling < 0 -> items.size
                "after" in at -> sibling + 1
                else -> sibling
            }
        items.add(index, item)
    }

    private fun collection(
        parent: DesignFields,
        name: String,
        root: Boolean,
    ): Any? {
        val style = parent["style"].stringFields()
        return when {
            name == "textFills" && root -> style["text"].stringFields()["fills"]
            name == "textFills" -> style["fills"]
            !root -> parent[name]
            name in setOf("fills", "strokes", "effects") -> style[name]
            name in setOf("paragraphs", "runs") -> parent["text"].stringFields()[name]
            name in setOf("segments", "regions") -> parent["network"].stringFields()[name]
            else -> parent[name]
        }
    }
}
